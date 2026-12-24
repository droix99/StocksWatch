package com.stockswatch.app

import org.json.JSONArray
import org.json.JSONObject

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
) {
    /** The price the change is measured from: the previous close, or 24 h ago for crypto. */
    val before get() = price / (1 + changePct / 100)
}

data class Alert(
    val id: Long,
    val symbol: String,
    val above: Boolean,
    val target: Double,
    val currency: String,
    val triggered: Boolean = false,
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
) {
    /** Null when the exchange rate is not known yet. */
    fun convert(amount: Double, from: String, to: String = display): Double? {
        if (from == to) return amount
        return amount * (usdRates[from] ?: return null) / (usdRates[to] ?: return null)
    }

    fun price(a: Asset, currency: String = display) = convert(a.price, a.currency, currency)
    fun value(a: Asset) = price(a)?.times(a.qty)

    val holdings get() = assets.filter { it.qty > 0 }
    val total get() = holdings.sumOf { value(it) ?: 0.0 }
    val totalBefore get() = holdings.sumOf { (convert(it.before, it.currency) ?: 0.0) * it.qty }

    /** Alerts whose target is reached, looking only at symbols with a [fresh] price. */
    fun dueAlerts(fresh: Set<String>) = alerts.filter { al ->
        val now = assets.find { it.symbol == al.symbol && it.symbol in fresh }?.let { price(it, al.currency) }
        !al.triggered && now != null && if (al.above) now >= al.target else now <= al.target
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
        .put("appTheme", appTheme).put("widgetTheme", widgetTheme)
        .put("usdRates", JSONObject(usdRates))
        .put("assets", JSONArray(assets.map {
            JSONObject().put("symbol", it.symbol).put("name", it.name).put("crypto", it.crypto)
                .put("currency", it.currency).put("price", it.price).put("changePct", it.changePct)
                .put("spark", JSONArray(it.spark)).put("qty", it.qty)
        }))
        .put("alerts", JSONArray(alerts.map {
            JSONObject().put("id", it.id).put("symbol", it.symbol).put("above", it.above)
                .put("target", it.target).put("currency", it.currency).put("triggered", it.triggered)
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
                    )
                },
                alerts = o.getJSONArray("alerts").objects().map {
                    Alert(it.getLong("id"), it.getString("symbol"), it.getBoolean("above"), it.getDouble("target"), it.getString("currency"), it.getBoolean("triggered"))
                },
                usdRates = rates.keys().asSequence().associateWith { rates.getDouble(it) },
                display = o.getString("display"),
                updatedAt = o.getLong("updatedAt"),
                disclaimerSeen = o.getBoolean("disclaimerSeen"),
                appSeconds = o.optInt("appSeconds", 60), // missing in data saved by 1.0
                backgroundMinutes = o.optInt("backgroundMinutes", 15),
                candles = o.optBoolean("candles"),
                appTheme = o.optInt("appTheme"),
                widgetTheme = o.optInt("widgetTheme"),
            )
        }
    }
}

fun JSONArray.objects() = List(length()) { getJSONObject(it) }
