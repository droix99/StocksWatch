package com.stockswatch.app

import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Date
import java.util.Locale

/** Put your own page here, for example https://buymeacoffee.com/yourname */
const val COFFEE_URL = "https://buymeacoffee.com/"

private val popular = listOf(
    Hit("BTC-USD", "Bitcoin", true, ""), Hit("ETH-USD", "Ethereum", true, ""), Hit("SOL-USD", "Solana", true, ""),
    Hit("AAPL", "Apple Inc.", false, "NASDAQ"), Hit("NVDA", "NVIDIA Corporation", false, "NASDAQ"),
    Hit("TSLA", "Tesla, Inc.", false, "NASDAQ"), Hit("SAP.DE", "SAP SE", false, "XETRA"), Hit("VOO", "Vanguard S&P 500 ETF", false, "NYSEArca"),
)

@Composable
fun AppScreen(symbol: String?, open: (String?) -> Unit) {
    val state by Repo.state.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var openHere by rememberSaveable { mutableStateOf<String?>(null) }
    var searching by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(symbol) { // from a notification or the widget
        if (symbol != null) { openHere = symbol; searching = false; open(null) }
    }
    val asset = state.assets.find { it.symbol == openHere }
    when {
        asset != null -> DetailScreen(state, asset) { openHere = null }
        searching -> SearchScreen(state, forWallet = tab == 1) { searching = false }
        else -> Scaffold(
            bottomBar = {
                NavigationBar {
                    listOf(R.string.watchlist to R.drawable.ic_trend, R.string.wallet to R.drawable.ic_wallet, R.string.settings to R.drawable.ic_settings)
                        .forEachIndexed { i, (label, icon) ->
                            NavigationBarItem(tab == i, { tab = i }, { AppIcon(icon, null) }, label = { Text(stringResource(label), maxLines = 1) })
                        }
                }
            },
            floatingActionButton = {
                val empty = if (tab == 0) state.assets.isEmpty() else state.holdings.isEmpty()
                if (tab != 2 && !empty) ExtendedFloatingActionButton({ searching = true }) {
                    AppIcon(R.drawable.ic_add, null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.add))
                }
            },
        ) { padding ->
            Box(Modifier.padding(padding)) {
                when (tab) {
                    0 -> WatchScreen(state, { searching = true }) { openHere = it }
                    1 -> WalletScreen(state, { searching = true }) { openHere = it }
                    else -> SettingsScreen(state)
                }
            }
        }
    }
    if (!state.disclaimerSeen) AlertDialog(
        onDismissRequest = {},
        title = { Text(stringResource(R.string.disclaimer_title)) },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) { Text(stringResource(R.string.disclaimer)) } },
        confirmButton = { TextButton({ Repo.update { it.copy(disclaimerSeen = true) } }) { Text(stringResource(R.string.understood)) } },
    )
}

@Composable
private fun Header(title: String, state: AppState) {
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        CurrencySwitch(state.display)
    }
}

@Composable
private fun EmptyScreen(icon: Int, text: String, onAdd: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(40.dp), Arrangement.Center, Alignment.CenterHorizontally) {
        AppIcon(icon, null, Modifier.size(56.dp))
        Text(text, Modifier.padding(vertical = 24.dp), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
        Button(onAdd) { Text(stringResource(R.string.add)) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RefreshableList(state: AppState, top: @Composable () -> Unit, assets: List<Asset>, row: @Composable (Asset) -> Unit) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    PullToRefreshBox(busy, { scope.launch { busy = true; try { failed = !Repo.refresh() } finally { busy = false } } }, Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp)) {
            item { top() }
            items(assets, { it.symbol }) {
                row(it)
                HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.outlineVariant)
            }
            item {
                val context = LocalContext.current
                val stamp = Date(state.updatedAt)
                Text(
                    if (failed) stringResource(R.string.refresh_failed)
                    else if (state.updatedAt == 0L) ""
                    else stringResource(R.string.updated, DateFormat.getMediumDateFormat(context).format(stamp) + " " + DateFormat.getTimeFormat(context).format(stamp)),
                    Modifier.fillMaxWidth().padding(20.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun WatchScreen(state: AppState, onAdd: () -> Unit, onOpen: (String) -> Unit) = Column {
    Header(stringResource(R.string.watchlist), state)
    if (state.assets.isEmpty()) return@Column EmptyScreen(R.drawable.ic_trend, stringResource(R.string.empty_watch), onAdd)
    val locale = currentLocale()
    RefreshableList(state, {}, state.assets) { a ->
        AssetRow(
            a, a.name, state.price(a)?.let { money(it, state.display, locale) } ?: "–", percent(a.changePct, locale),
            bell = state.alerts.any { it.symbol == a.symbol && !it.triggered }, spark = true,
        ) { onOpen(a.symbol) }
    }
}

@Composable
private fun AssetRow(a: Asset, subtitle: String, main: String, sub: String, bell: Boolean = false, spark: Boolean = false, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Badge(ticker(a))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(ticker(a), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (bell) AppIcon(R.drawable.ic_bell, stringResource(R.string.alerts), Modifier.padding(start = 6.dp).size(14.dp))
            }
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (spark) PriceLine(a.spark, trendColor(a.changePct), Modifier.size(56.dp, 28.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(main, fontWeight = FontWeight.SemiBold, maxLines = 1, style = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum"))
            Text(sub, color = trendColor(a.changePct), maxLines = 1, style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"))
        }
    }
}

@Composable
private fun WalletScreen(state: AppState, onAdd: () -> Unit, onOpen: (String) -> Unit) = Column {
    Header(stringResource(R.string.wallet), state)
    if (state.holdings.isEmpty()) return@Column EmptyScreen(R.drawable.ic_wallet, stringResource(R.string.empty_wallet), onAdd)
    val locale = currentLocale()
    val total = state.total
    val change = total - state.totalBefore
    val top = @Composable {
        Card(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), colors = CardDefaults.cardColors(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)) {
            Column(Modifier.padding(20.dp)) {
                Text(stringResource(R.string.total), style = MaterialTheme.typography.bodyMedium)
                Text("≈ " + money(total, state.display, locale), style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold, maxLines = 1, autoSize = TextAutoSize.StepBased(maxFontSize = 32.sp))
                if (total > 0) Text(
                    signedMoney(change, state.display, locale) + "  (" + percent(change / state.totalBefore * 100, locale) + ")",
                    style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium,
                )
                if (state.holdings.any { state.value(it) == null }) Text(stringResource(R.string.rate_missing), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
    RefreshableList(state, top, state.holdings.sortedByDescending { state.value(it) ?: 0.0 }) { a ->
        AssetRow(a, quantity(a.qty, locale) + " × " + (state.price(a)?.let { money(it, state.display, locale) } ?: "–"),
            state.value(a)?.let { money(it, state.display, locale) } ?: "–", percent(a.changePct, locale)) { onOpen(a.symbol) }
    }
}

@Composable
private fun SearchScreen(state: AppState, forWallet: Boolean, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    var text by rememberSaveable { mutableStateOf("") }
    var hits by remember { mutableStateOf<List<Hit>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf<String?>(null) }
    var pending by remember { mutableStateOf<Asset?>(null) }
    val snack = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    val addFailed = stringResource(R.string.add_failed)
    val owned = state.assets.associateBy { it.symbol }

    LaunchedEffect(text) {
        failed = false
        hits = null
        if (text.isBlank()) return@LaunchedEffect
        delay(350)
        try {
            hits = Yahoo.search(text.trim())
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        }
    }
    LaunchedEffect(Unit) { focus.requestFocus() }

    fun pick(hit: Hit) {
        val known = owned[hit.symbol]
        if (known != null) {
            if (forWallet) pending = known
            return
        }
        scope.launch {
            loading = hit.symbol
            try {
                val asset = Repo.load(hit)
                if (forWallet) pending = asset else { Repo.put(asset); onClose() }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                snack.showSnackbar(addFailed)
            } finally {
                loading = null
            }
        }
    }

    Scaffold(
        Modifier.imePadding(),
        topBar = {
            Row(Modifier.statusBarsPadding().padding(start = 4.dp, end = 20.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClose) { AppIcon(R.drawable.ic_back, stringResource(R.string.back)) }
                OutlinedTextField(text, { text = it }, Modifier.weight(1f).focusRequester(focus), placeholder = { Text(stringResource(R.string.search_hint), maxLines = 1, overflow = TextOverflow.Ellipsis) }, leadingIcon = { AppIcon(R.drawable.ic_search, null) }, singleLine = true, shape = MaterialTheme.shapes.extraLarge)
            }
        },
        snackbarHost = { SnackbarHost(snack) },
    ) { padding ->
        val blank = text.isBlank()
        val mine = if (forWallet) state.assets.map { Hit(it.symbol, it.name, it.crypto, "") } else emptyList()
        val shown = if (blank) (mine + popular).distinctBy { it.symbol } else hits
        LazyColumn(Modifier.padding(padding).fillMaxSize()) {
            if (blank) item { SectionTitle(stringResource(if (mine.isEmpty()) R.string.popular else R.string.suggestions)) }
            when {
                failed -> item { Text(stringResource(R.string.search_failed), Modifier.padding(20.dp), color = MaterialTheme.colorScheme.error) }
                shown == null -> item { Box(Modifier.fillMaxWidth().padding(40.dp), Alignment.Center) { CircularProgressIndicator() } }
                shown.isEmpty() -> item { Text(stringResource(R.string.no_results), Modifier.padding(20.dp)) }
                else -> items(shown, { it.symbol }) { hit ->
                    val onList = hit.symbol in owned
                    Row(Modifier.fillMaxWidth().clickable(enabled = loading == null && (forWallet || !onList)) { pick(hit) }.padding(horizontal = 20.dp, vertical = 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                        Badge(hit.symbol)
                        Column(Modifier.weight(1f)) {
                            Text(hit.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(listOf(hit.symbol, if (hit.crypto) stringResource(R.string.crypto) else hit.exchange).filter { it.isNotEmpty() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        when {
                            loading == hit.symbol -> CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                            onList && !forWallet -> Text(stringResource(R.string.on_list), style = MaterialTheme.typography.bodySmall)
                            else -> AppIcon(R.drawable.ic_add, null)
                        }
                    }
                }
            }
        }
    }
    pending?.let { a ->
        QuantityDialog(state, a, { pending = null }) { qty ->
            if (qty > 0 || a.symbol in owned) Repo.put(a.copy(qty = qty))
            pending = null
            onClose()
        }
    }
}

@Composable
private fun QuantityDialog(state: AppState, a: Asset, onDismiss: () -> Unit, onSave: (Double) -> Unit) {
    val locale = currentLocale()
    NumberDialog(
        title = a.name, label = stringResource(R.string.quantity), initial = if (a.qty > 0) plain(a.qty) else "", suffix = ticker(a),
        preview = { q -> quantity(q, locale) + " " + ticker(a) + (state.price(a)?.let { " ≈ " + money(it * q, state.display, locale) } ?: "") },
        onDismiss = onDismiss, onSave = onSave,
    )
}

@Composable
private fun SectionTitle(text: String) =
    Text(text, Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 8.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

@Composable
private fun DetailScreen(state: AppState, a: Asset, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val locale = currentLocale()
    val context = LocalContext.current
    var range by rememberSaveable { mutableStateOf(Range.Day) }
    var loaded by remember { mutableStateOf<Quote?>(null) }
    var failed by remember { mutableStateOf(false) }
    var dialog by rememberSaveable { mutableStateOf("") }
    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    fun show(amount: Double) = state.convert(amount, a.currency)?.let { money(it, state.display, locale) } ?: "–"

    LaunchedEffect(a.symbol, range) {
        loaded = null
        failed = false
        if (range != Range.Day) try {
            loaded = Yahoo.chart(a.symbol, a.crypto, range)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        }
    }
    val closes = if (range == Range.Day) a.spark else loaded?.closes
    val change = if (range == Range.Day) a.changePct else closes?.takeIf { it.size > 1 }?.let { (a.price / it.first() - 1) * 100 }

    Scaffold(topBar = {
        Row(Modifier.statusBarsPadding().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClose) { AppIcon(R.drawable.ic_back, stringResource(R.string.back)) }
            Text(a.name, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            IconButton({ dialog = "delete" }) { AppIcon(R.drawable.ic_delete, stringResource(R.string.delete)) }
        }
    }) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
            Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(show(a.price), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold, maxLines = 1, autoSize = TextAutoSize.StepBased(maxFontSize = 36.sp))
                    Text(
                        (change?.let { percent(it, locale) + "  " } ?: "") + stringResource(if (range == Range.Day && a.crypto) R.string.last_24h else range.label),
                        color = trendColor(change ?: 0.0), fontWeight = FontWeight.Medium,
                    )
                }
                CurrencySwitch(state.display)
            }
            Box(Modifier.fillMaxWidth().height(200.dp).padding(vertical = 16.dp), Alignment.Center) {
                when {
                    failed -> Text(stringResource(R.string.chart_failed), Modifier.padding(horizontal = 20.dp))
                    closes == null -> CircularProgressIndicator()
                    closes.size > 1 -> {
                        // shortcut: past prices use today's exchange rate, load a rate history if exact past values matter
                        val desc = stringResource(R.string.chart_desc, show(closes.min()), show(closes.max()))
                        PriceLine(closes, trendColor(change ?: 0.0), Modifier.fillMaxSize().semantics { contentDescription = desc }, fill = true)
                    }
                }
            }
            if (closes != null && closes.size > 1) Text(
                "↓ ${show(closes.min())}   ↑ ${show(closes.max())}", Modifier.padding(horizontal = 20.dp),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(Modifier.padding(horizontal = 20.dp, vertical = 4.dp), Arrangement.spacedBy(8.dp)) {
                Range.entries.forEach { FilterChip(range == it, { range = it }, { Text(stringResource(it.label)) }) }
            }

            SectionTitle(stringResource(R.string.alerts))
            state.alerts.filter { it.symbol == a.symbol }.forEach { al ->
                Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    AppIcon(R.drawable.ic_bell, null, Modifier.size(20.dp))
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(if (al.above) R.string.rises_to else R.string.falls_to, money(al.target, al.currency, locale)))
                        if (al.triggered) Text(stringResource(R.string.reached), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    }
                    IconButton({ Repo.removeAlert(al.id) }) { AppIcon(R.drawable.ic_delete, stringResource(R.string.delete), Modifier.size(20.dp)) }
                }
            }
            TextButton({ dialog = "alert" }, Modifier.padding(horizontal = 8.dp)) { Text(stringResource(R.string.add_alert)) }
            if (state.alerts.any { it.symbol == a.symbol }) NotificationsOff()
            Text(stringResource(R.string.alert_info), Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

            SectionTitle(stringResource(R.string.wallet))
            if (a.qty > 0) Text(quantity(a.qty, locale) + " " + ticker(a) + " ≈ " + show(a.price * a.qty), Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.bodyLarge)
            TextButton({ dialog = "qty" }, Modifier.padding(horizontal = 8.dp)) { Text(stringResource(if (a.qty > 0) R.string.edit_quantity else R.string.add_quantity)) }
        }
    }

    when (dialog) {
        "delete" -> AlertDialog(
            onDismissRequest = { dialog = "" },
            title = { Text(stringResource(R.string.remove_title, a.name)) },
            text = { Text(stringResource(R.string.remove_text)) },
            confirmButton = { TextButton({ Repo.remove(a.symbol); onClose() }) { Text(stringResource(R.string.delete)) } },
            dismissButton = { TextButton({ dialog = "" }) { Text(stringResource(R.string.cancel)) } },
        )
        "qty" -> QuantityDialog(state, a, { dialog = "" }) { Repo.setQty(a.symbol, it); dialog = "" }
        "alert" -> {
            val now = state.price(a)
            NumberDialog(
                title = stringResource(R.string.add_alert), label = stringResource(R.string.target), suffix = state.display,
                preview = { t ->
                    if (now == null || t <= 0 || t == now) null
                    else stringResource(if (t > now) R.string.rises_to else R.string.falls_to, money(t, state.display, locale))
                },
                onDismiss = { dialog = "" },
            ) { t ->
                Repo.addAlert(a.symbol, t > now!!, t)
                dialog = ""
                if (Build.VERSION.SDK_INT >= 33 && !canNotify(context)) askPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}

/** Shows a warning with a way to fix it, only while notifications are blocked. */
@Composable
private fun NotificationsOff() {
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(canNotify(context)) }
    LifecycleResumeEffect(Unit) { allowed = canNotify(context); onPauseOrDispose {} }
    if (allowed) return
    Card(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp)) {
            Text(stringResource(R.string.notif_off))
            TextButton({ context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)) }) { Text(stringResource(R.string.turn_on)) }
        }
    }
}

@Composable
private fun SettingsScreen(state: AppState) = Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
    Header(stringResource(R.string.settings), state)
    NotificationsOff()

    var menu by remember { mutableStateOf(false) }
    val current = AppCompatDelegate.getApplicationLocales()[0]?.language
    val system = stringResource(R.string.system_language)
    fun nameOf(tag: String?) = tag?.let { Locale.forLanguageTag(it) }?.let { l -> l.getDisplayLanguage(l).replaceFirstChar { it.titlecase(l) } } ?: system
    Box {
        Column(Modifier.fillMaxWidth().clickable { menu = true }.padding(horizontal = 20.dp, vertical = 16.dp)) {
            Text(stringResource(R.string.language), fontWeight = FontWeight.SemiBold)
            Text(nameOf(current), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        DropdownMenu(menu, { menu = false }) {
            listOf(null, "en", "sl", "hr", "de", "it", "es").forEach { tag ->
                DropdownMenuItem({ Text(nameOf(tag)) }, {
                    menu = false
                    AppCompatDelegate.setApplicationLocales(tag?.let(LocaleListCompat::forLanguageTags) ?: LocaleListCompat.getEmptyLocaleList())
                })
            }
        }
    }

    val links = LocalUriHandler.current
    Card({ links.openUri(COFFEE_URL) }, Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), colors = CardDefaults.cardColors(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)) {
        Row(Modifier.padding(20.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            AppIcon(R.drawable.ic_coffee, null, Modifier.size(28.dp))
            Column {
                Text("Buy me a coffee", fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.coffee_text), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }

    SectionTitle(stringResource(R.string.disclaimer_title))
    Text(stringResource(R.string.disclaimer), Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text("StocksWatch " + BuildConfig.VERSION_NAME, Modifier.padding(20.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
