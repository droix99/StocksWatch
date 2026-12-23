package com.stockswatch.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class Hit(val symbol: String, val name: String, val crypto: Boolean, val exchange: String)
data class Quote(val currency: String, val price: Double, val changePct: Double, val closes: List<Double>)

enum class Range(val label: Int, val query: String) {
    Day(R.string.range_day, "range=1d&interval=15m"),
    Week(R.string.range_week, "range=5d&interval=1h"),
    Month(R.string.range_month, "range=1mo&interval=1d"),
    Year(R.string.range_year, "range=1y&interval=1wk"),
}

// shortcut: unofficial Yahoo Finance endpoint without a key or guarantee, move to a licensed feed before a commercial release
object Yahoo {
    private val io = Dispatchers.IO.limitedParallelism(6)
    private val hosts = listOf("query1", "query2")

    suspend fun chart(symbol: String, crypto: Boolean, range: Range): Quote {
        // A crypto "day" starts at UTC midnight, but its change is over 24 h: take 2 days and cut.
        val day = crypto && range == Range.Day
        val query = if (day) "range=2d&interval=15m" else range.query
        return parseChart(get("/v8/finance/chart/${enc(symbol)}?$query"), lastSeconds = if (day) 86_400 else null)
    }

    suspend fun search(text: String): List<Hit> =
        parseSearch(get("/v1/finance/search?q=${enc(text)}&quotesCount=15&newsCount=0"))

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private suspend fun get(path: String): String = withContext(io) {
        var error: IOException? = null
        for (host in hosts) {
            val c = URL("https://$host.finance.yahoo.com$path").openConnection() as HttpURLConnection
            try {
                c.connectTimeout = 10_000
                c.readTimeout = 10_000
                c.setRequestProperty("User-Agent", "Mozilla/5.0 (Android)")
                if (c.responseCode == 200) return@withContext c.inputStream.bufferedReader().readText()
                error = IOException("HTTP ${c.responseCode}")
            } catch (e: IOException) {
                error = e
            } finally {
                c.disconnect()
            }
        }
        throw error!!
    }
}

/** Yahoo quotes some exchanges in hundredths of the currency. */
private val hundredths = mapOf("GBp" to "GBP", "GBX" to "GBP", "ILA" to "ILS", "ZAc" to "ZAR")

fun parseChart(json: String, lastSeconds: Long? = null): Quote {
    val r = JSONObject(json).getJSONObject("chart").getJSONArray("result").getJSONObject(0)
    val meta = r.getJSONObject("meta")
    val raw = meta.getString("currency")
    val unit = if (raw in hundredths) 0.01 else 1.0
    val price = meta.getDouble("regularMarketPrice")
    val times = r.optJSONArray("timestamp")
    val closes = r.optJSONObject("indicators")?.optJSONArray("quote")?.optJSONObject(0)?.optJSONArray("close")
    val from = lastSeconds?.let { meta.getLong("regularMarketTime") - it } ?: 0
    val points = (0 until minOf(times?.length() ?: 0, closes?.length() ?: 0))
        .filter { !closes!!.isNull(it) && times!!.getLong(it) >= from }
        .map { closes!!.getDouble(it) * unit }
    val before = meta.optDouble("chartPreviousClose")
    val pct = meta.optDouble("regularMarketChangePercent", (price / before - 1) * 100)
    return Quote(hundredths[raw] ?: raw, price * unit, if (pct.isFinite()) pct else 0.0, points)
}

fun parseSearch(json: String): List<Hit> =
    JSONObject(json).getJSONArray("quotes").objects()
        .filter { it.optString("quoteType") in setOf("EQUITY", "ETF", "CRYPTOCURRENCY", "MUTUALFUND") && it.has("symbol") }
        .map {
            val symbol = it.getString("symbol")
            val name = it.optString("longname").ifEmpty { it.optString("shortname") }.ifEmpty { symbol }
            val crypto = it.getString("quoteType") == "CRYPTOCURRENCY"
            Hit(symbol, if (crypto) name.removeSuffix(" USD") else name, crypto, it.optString("exchDisp"))
        }
