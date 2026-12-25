package com.stockswatch.app

import org.json.JSONArray
import org.json.JSONObject
import java.util.Currency
import kotlin.math.abs

/** Price and spark are in [currency], always a main unit (GBP, never pence). */
data class Asset(
    val symbol: String,
    val name: String,
    val crypto: Boolean,
    val currency: String,
    val price: Double,
    val changePct: Double,
    val spark: List<Double>,
    val qty: Double = 0.0,
    /** Average price paid for one unit, 0 when not given. It stays in the currency it was typed in. */
    val cost: Double = 0.0,
    val costCurrency: String = "USD",
    /** Where the price came from and when, 0 when not known. */
    val source: String = Yahoo.NAME,
    val updatedAt: Long = 0,
) {
    fun with(q: Quote) = copy(currency = q.currency, price = q.price, changePct = q.changePct, spark = q.closes, source = q.source, updatedAt = System.currentTimeMillis())

    /** The price the change is measured from: the previous close, or 24 h ago for crypto. */
    val before get() = price / (1 + changePct / 100)
}

/** A price alert fires once at [target]. A [daily] one fires at a move of [target] percent, once per trading day. */
data class Alert(
    val id: Long,
    val symbol: String,
    val above: Boolean,
    val target: Double,
    val currency: String,
    val triggered: Boolean = false,
    val daily: Boolean = false,
    /** [Quote.time] of the last daily notification. */
    val firedAt: Long = 0,
)

data class AppState(
    val assets: List<Asset> = emptyList(),
    val alerts: List<Alert> = emptyList(),
    /** How many USD one unit of the currency is worth. */
    val usdRates: Map<String, Double> = mapOf("USD" to 1.0),
    val display: String = "EUR",
    val updatedAt: Long = 0,
    val disclaimerSeen: Boolean = false,
    /** How often prices refresh while the app is open. */
    val appSeconds: Int = 60,
    /** How often the background check runs, for the widget and alerts. Android allows 15 or more. */
    val backgroundMinutes: Int = 15,
    /** The detail chart shows candles instead of a line. */
    val candles: Boolean = false,
    /** 0 follows the phone, 1 is light, 2 is dark: the same numbers as UiModeManager.MODE_NIGHT_AUTO, NO and YES. */
    val appTheme: Int = 0,
    val widgetTheme: Int = 0,
    /** The wallet shows no amounts and quantities, only percentages. */
    val hideAmounts: Boolean = false,
) {
    /** Null when the exchange rate is not known yet. */
    fun convert(amount: Double, from: String, to: String = display): Double? {
        if (from == to) return amount
        return amount * (usdRates[from] ?: return null) / (usdRates[to] ?: return null)
    }

    fun price(a: Asset, currency: String = display) = convert(a.price, a.currency, currency)
    fun value(a: Asset) = price(a)?.times(a.qty)

    /** What was paid for the holding, null when unknown. */
    fun paid(a: Asset) = if (a.cost > 0) convert(a.cost, a.costCurrency)?.times(a.qty) else null
    fun profit(a: Asset): Double? = paid(a)?.let { value(a)?.minus(it) }

    val holdings get() = assets.filter { it.qty > 0 }
    val total get() = holdings.sumOf { value(it) ?: 0.0 }
    val totalBefore get() = holdings.sumOf { (convert(it.before, it.currency) ?: 0.0) * it.qty }

    /** Alerts whose target is reached, looking only at symbols with a [fresh] price, given with its [Quote.time]. */
    fun dueAlerts(fresh: Map<String, Long>) = alerts.filter { al ->
        val a = assets.find { it.symbol == al.symbol } ?: return@filter false
        val time = fresh[al.symbol] ?: return@filter false
        if (al.daily) {
            // The change of a stock stays the same over a weekend, the one of crypto always covers the last 24 hours.
            val again = al.firedAt == 0L || if (a.crypto) time - al.firedAt >= DAY else time / DAY != al.firedAt / DAY
            return@filter again && abs(a.changePct) >= al.target
        }
        val now = price(a, al.currency) ?: return@filter false
        !al.triggered && if (al.above) now >= al.target else now <= al.target
    }

    /** Puts the asset in the place of [target], which shifts towards the old place. */
    fun moved(symbol: String, target: String): AppState {
        val from = assets.indexOfFirst { it.symbol == symbol }
        val to = assets.indexOfFirst { it.symbol == target }
        if (from < 0 || to < 0) return this
        return copy(assets = assets.toMutableList().apply { add(to, removeAt(from)) })
    }

    fun toJson(): String = JSONObject()
        .put("display", display).put("updatedAt", updatedAt).put("disclaimerSeen", disclaimerSeen)
        .put("appSeconds", appSeconds).put("backgroundMinutes", backgroundMinutes).put("candles", candles)
        .put("appTheme", appTheme).put("widgetTheme", widgetTheme).put("hideAmounts", hideAmounts)
        .put("usdRates", JSONObject(usdRates))
        .put("assets", JSONArray(assets.map {
            JSONObject().put("symbol", it.symbol).put("name", it.name).put("crypto", it.crypto)
                .put("currency", it.currency).put("price", it.price).put("changePct", it.changePct)
                .put("spark", JSONArray(it.spark)).put("qty", it.qty).put("cost", it.cost).put("costCurrency", it.costCurrency)
                .put("source", it.source).put("updatedAt", it.updatedAt)
        }))
        .put("alerts", JSONArray(alerts.map {
            JSONObject().put("id", it.id).put("symbol", it.symbol).put("above", it.above)
                .put("target", it.target).put("currency", it.currency).put("triggered", it.triggered)
                .put("daily", it.daily).put("firedAt", it.firedAt)
        }))
        .toString()

    companion object {
        fun fromJson(json: String): AppState {
            val o = JSONObject(json)
            val rates = o.getJSONObject("usdRates")
            return AppState(
                assets = o.getJSONArray("assets").objects().map { a ->
                    val spark = a.getJSONArray("spark")
                    Asset(
                        a.getString("symbol"), a.getString("name"), a.getBoolean("crypto"), a.getString("currency"),
                        a.getDouble("price"), a.getDouble("changePct"),
                        List(spark.length()) { spark.getDouble(it) }, a.getDouble("qty"),
                        a.optDouble("cost", 0.0), a.optString("costCurrency", "USD"),
                        a.optString("source", Yahoo.NAME), a.optLong("updatedAt"),
                    )
                },
                alerts = o.getJSONArray("alerts").objects().map {
                    Alert(it.getLong("id"), it.getString("symbol"), it.getBoolean("above"), it.getDouble("target"), it.getString("currency"), it.getBoolean("triggered"), it.optBoolean("daily"), it.optLong("firedAt"))
                },
                usdRates = rates.keys().asSequence().associateWith { rates.getDouble(it) },
                display = o.getString("display"),
                updatedAt = o.getLong("updatedAt"),
                disclaimerSeen = o.getBoolean("disclaimerSeen"),
                appSeconds = o.optInt("appSeconds", 60).coerceAtLeast(60), // missing in data saved by 1.0, and 30 until 1.7
                backgroundMinutes = o.optInt("backgroundMinutes", 15),
                candles = o.optBoolean("candles"),
                appTheme = o.optInt("appTheme"),
                widgetTheme = o.optInt("widgetTheme"),
                hideAmounts = o.optBoolean("hideAmounts"),
            )
        }

        /** Reads an exported file. It can be damaged or edited, so whatever would crash the app later is refused here. */
        fun fromFile(json: String): AppState {
            val s = fromJson(json)
            require(s.display == "USD" || s.display == "EUR")
            (s.assets.flatMap { listOf(it.currency, it.costCurrency) } + s.alerts.map { it.currency } + s.usdRates.keys).forEach(Currency::getInstance)
            require(s.assets.all { a -> a.symbol.isNotBlank() && a.price > 0 && a.qty >= 0 && a.cost >= 0 && (a.spark + a.price + a.changePct + a.qty + a.cost).all(Double::isFinite) })
            require(s.alerts.all { it.target > 0 && it.target.isFinite() })
            require(s.usdRates.values.all { it > 0 && it.isFinite() })
            val symbols = s.assets.map { it.symbol }.toSet()
            return s.copy(
                assets = s.assets.distinctBy { it.symbol },
                alerts = s.alerts.filter { it.symbol in symbols }.distinctBy { it.id },
                usdRates = s.usdRates + ("USD" to 1.0),
                appSeconds = s.appSeconds.takeIf { it in setOf(60, 300, 900) } ?: 60,
                backgroundMinutes = s.backgroundMinutes.takeIf { it in setOf(15, 30, 60) } ?: 15,
                appTheme = s.appTheme.coerceIn(0, 2),
                widgetTheme = s.widgetTheme.coerceIn(0, 2),
            )
        }
    }
}

const val DAY = 86_400L

fun JSONArray.objects() = List(length()) { getJSONObject(it) }
