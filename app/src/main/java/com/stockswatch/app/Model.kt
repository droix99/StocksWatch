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
)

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
    val totalBefore get() = holdings.sumOf { (value(it) ?: 0.0) / (1 + it.changePct / 100) }

    /** Alerts whose target is reached, looking only at symbols with a [fresh] price. */
    fun dueAlerts(fresh: Set<String>) = alerts.filter { al ->
        val now = assets.find { it.symbol == al.symbol && it.symbol in fresh }?.let { price(it, al.currency) }
        !al.triggered && now != null && if (al.above) now >= al.target else now <= al.target
    }

    fun toJson(): String = JSONObject()
        .put("display", display).put("updatedAt", updatedAt).put("disclaimerSeen", disclaimerSeen)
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
            )
        }
    }
}

fun JSONArray.objects() = List(length()) { getJSONObject(it) }
