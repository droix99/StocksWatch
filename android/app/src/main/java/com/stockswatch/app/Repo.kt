package com.stockswatch.app

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.util.Log
import androidx.core.content.edit
import androidx.glance.appwidget.updateAll
import androidx.work.ExistingPeriodicWorkPolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.util.Currency
import java.util.Locale

/** The single source of truth for the screens, the widget and the background check (all one process). */
object Repo {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private lateinit var app: Context
    private lateinit var prefs: SharedPreferences
    private val _state = MutableStateFlow(AppState())
    val state: StateFlow<AppState> = _state
    private val refreshing = Mutex()

    /** The last refresh could not load everything, so some prices are older. */
    val failed = MutableStateFlow(false)

    /** A later version that can be downloaded, such as "1.8". */
    val newVersion = MutableStateFlow<String?>(null)

    fun init(context: Context) {
        app = context
        prefs = context.getSharedPreferences("stockswatch", Context.MODE_PRIVATE)
        _state.value = prefs.getString("state", null)?.let(AppState::fromJson) ?: AppState(display = defaultCurrency())
        scope.launch { state.collectLatest { delay(300); PricesWidget().updateAll(app) } }
    }

    private fun defaultCurrency() =
        if (runCatching { Currency.getInstance(Locale.getDefault()).currencyCode }.getOrNull() == "EUR") "EUR" else "USD"

    @Synchronized
    fun update(change: (AppState) -> AppState) {
        _state.value = change(_state.value)
        prefs.edit { putString("state", _state.value.toJson()) }
    }

    /** Loads the price and exchange rate, without saving the asset. Throws when the price cannot be loaded. */
    suspend fun load(hit: Hit): Asset {
        val q = Prices.latest(hit.symbol, hit.crypto)
        val rates = loadRates(setOf(q.currency, "EUR") - state.value.usdRates.keys)
        update { it.copy(usdRates = it.usdRates + rates) }
        return Asset(hit.symbol, hit.name, hit.crypto, q.currency, q.price, q.changePct, q.closes).with(q)
    }

    /** Adds the asset, or replaces the one with the same symbol. */
    fun put(asset: Asset) = update { s ->
        val known = s.assets.any { it.symbol == asset.symbol }
        s.copy(assets = if (known) s.assets.map { if (it.symbol == asset.symbol) asset else it } else s.assets + asset)
    }

    /** Saves only the amount and the price paid, the market price can be newer than the one in [a]. */
    fun setHolding(a: Asset) =
        update { s -> s.copy(assets = s.assets.map { if (it.symbol == a.symbol) it.copy(qty = a.qty, cost = a.cost, costCurrency = a.costCurrency) else it }) }

    fun remove(symbol: String) =
        update { s -> s.copy(assets = s.assets.filter { it.symbol != symbol }, alerts = s.alerts.filter { it.symbol != symbol }) }

    fun move(symbol: String, target: String) = update { it.moved(symbol, target) }

    fun setBackgroundMinutes(minutes: Int) {
        update { it.copy(backgroundMinutes = minutes) }
        schedulePrices(app, minutes, ExistingPeriodicWorkPolicy.UPDATE)
    }

    fun setAppTheme(theme: Int) {
        update { it.copy(appTheme = theme) }
        applyTheme(app, theme)
    }

    fun addAlert(symbol: String, above: Boolean, target: Double, daily: Boolean) =
        update { it.copy(alerts = it.alerts + Alert(System.currentTimeMillis(), symbol, above, target, it.display, daily = daily)) }

    fun removeAlert(id: Long) = update { s -> s.copy(alerts = s.alerts.filter { it.id != id }) }

    /** Throws when the file cannot be written. */
    suspend fun export(file: Uri) = withContext(Dispatchers.IO) {
        app.contentResolver.openOutputStream(file, "wt")!!.use { it.write(state.value.toJson().toByteArray()) }
    }

    /** Throws when it is not a file from [export]. Nothing is changed yet. */
    suspend fun read(file: Uri): AppState = withContext(Dispatchers.IO) {
        val text = CharArray(5_000_000) // far more than any real list, but a wrongly picked video must not fill the memory
        var size = 0
        app.contentResolver.openInputStream(file)!!.bufferedReader().use {
            while (size < text.size) size += it.read(text, size, text.size - size).takeIf { n -> n > 0 } ?: break
        }
        require(size < text.size)
        AppState.fromFile(String(text, 0, size))
    }

    fun restore(saved: AppState) {
        update { saved.copy(disclaimerSeen = it.disclaimerSeen) }
        applyTheme(app, saved.appTheme)
        schedulePrices(app, saved.backgroundMinutes, ExistingPeriodicWorkPolicy.UPDATE)
        scope.launch { refresh() }
    }

    /** Fetches all prices, sends due alerts and redraws the widget. False if anything could not be loaded. */
    suspend fun refresh(): Boolean = refreshing.withLock {
        val before = state.value
        if (before.assets.isEmpty()) return true
        // shortcut: one request per asset, switch to a batch endpoint if lists grow past ~50
        val quotes = fetchAll(before.assets.associate { it.symbol to it.crypto })
        val wanted = before.assets.map { it.currency }.toSet() + "EUR"
        val rates = loadRates(wanted - "USD")
        update { s ->
            s.copy(
                assets = s.assets.map { a ->
                    quotes[a.symbol]?.let(a::with) ?: a
                },
                usdRates = s.usdRates + rates,
                updatedAt = if (quotes.isEmpty()) s.updatedAt else System.currentTimeMillis(),
            )
        }
        val sent = state.value.let { s -> s.dueAlerts(quotes.mapValues { it.value.time }).filter { notifyAlert(app, s, it) } }.map { it.id }
        if (sent.isNotEmpty()) update { s ->
            s.copy(alerts = s.alerts.map {
                if (it.id !in sent) it else if (it.daily) it.copy(firedAt = quotes.getValue(it.symbol).time.coerceAtLeast(1)) else it.copy(triggered = true)
            })
        }
        PricesWidget().updateAll(app)
        (quotes.size == before.assets.size && rates.size == (wanted - "USD").size).also { failed.value = !it }
    }

    /** Nobody updates an app from GitHub, so it asks itself, at most once a day. */
    suspend fun checkVersion() {
        val now = System.currentTimeMillis()
        if (now - prefs.getLong("versionAt", 0) > 86_400_000) try {
            val tag = JSONObject(httpGet(RELEASE_API)).getString("tag_name")
            prefs.edit { putString("version", tag).putLong("versionAt", now) }
        } catch (e: IOException) { // no network or no public release: ask again when the app opens
            Log.i("StocksWatch", "No version found: $e")
        } catch (e: JSONException) {
            Log.w("StocksWatch", "No version found: $e")
        }
        newVersion.value = prefs.getString("version", null)?.takeIf { isNewer(it, BuildConfig.VERSION_NAME) }?.removePrefix("v")
    }

    private suspend fun loadRates(currencies: Set<String>) =
        fetchAll((currencies - "USD").associate { "${it}USD=X" to false }).map { (k, v) -> k.take(3) to v.price }.toMap()

    private suspend fun fetchAll(symbols: Map<String, Boolean>): Map<String, Quote> = coroutineScope {
        symbols.map { (symbol, crypto) ->
            async {
                try {
                    symbol to Prices.latest(symbol, crypto)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) { // network or an unexpected reply: keep the last known price
                    Log.w("StocksWatch", "No price for $symbol: $e")
                    null
                }
            }
        }.awaitAll().filterNotNull().toMap()
    }
}
