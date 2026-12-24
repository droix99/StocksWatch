package com.stockswatch.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class Hit(val symbol: String, val name: String, val crypto: Boolean, val exchange: String)
/** [time] is in seconds. */
data class Candle(val time: Long, val open: Double, val high: Double, val low: Double, val close: Double)
data class Quote(
    val currency: String, val price: Double, val changePct: Double, val candles: List<Candle>,
    val yearLow: Double? = null, val yearHigh: Double? = null,
    /** When the price was set, in seconds of the exchange's own clock, so that dividing by a day gives the trading day. */
    val time: Long = 0,
) {
    val closes get() = candles.map { it.close }
}

/** [step] is the time between two candles in seconds. */
enum class Range(val label: Int, val query: String, val step: Long) {
    Day(R.string.range_day, "range=1d&interval=5m", 300),
    Week(R.string.range_week, "range=5d&interval=30m", 1800),
    Month(R.string.range_month, "range=1mo&interval=1d", 86_400),
    Year(R.string.range_year, "range=1y&interval=1wk", 604_800),
}

// shortcut: unofficial Yahoo Finance endpoint without a key or guarantee, move to a licensed feed before a commercial release
object Yahoo {
    private val io = Dispatchers.IO.limitedParallelism(6)
    private val hosts = listOf("query1", "query2")

    /** The latest price with a coarse day of prices, light enough to ask for often. */
    suspend fun latest(symbol: String, crypto: Boolean) = load(symbol, crypto, day = true, "range=1d&interval=15m")

    suspend fun chart(symbol: String, crypto: Boolean, range: Range) = load(symbol, crypto, range == Range.Day, range.query)

    private suspend fun load(symbol: String, crypto: Boolean, day: Boolean, dayQuery: String): Quote {
        // A crypto "day" starts at UTC midnight, but its change is over 24 h: take 2 days and cut.
        val cut = crypto && day
        val query = if (cut) dayQuery.replace("range=1d", "range=2d") else dayQuery
        return parseChart(get("/v8/finance/chart/${enc(symbol)}?$query"), lastSeconds = if (cut) 86_400 else null)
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
    val prices = r.optJSONObject("indicators")?.optJSONArray("quote")?.optJSONObject(0)
    val closes = prices?.optJSONArray("close")
    val from = lastSeconds?.let { meta.getLong("regularMarketTime") - it } ?: 0
    val points = (0 until minOf(times?.length() ?: 0, closes?.length() ?: 0))
        .filter { !closes!!.isNull(it) && times!!.getLong(it) >= from }
        .map { i ->
            val close = closes!!.getDouble(i)
            fun at(key: String) = prices.optJSONArray(key)?.optDouble(i)?.takeIf { it.isFinite() } ?: close
            Candle(times!!.getLong(i), at("open") * unit, at("high") * unit, at("low") * unit, close * unit)
        }
    fun year(key: String) = meta.optDouble(key).takeIf { it.isFinite() }?.times(unit)
    val before = meta.optDouble("chartPreviousClose")
    val pct = meta.optDouble("regularMarketChangePercent", (price / before - 1) * 100)
    return Quote(hundredths[raw] ?: raw, price * unit, if (pct.isFinite()) pct else 0.0, points, year("fiftyTwoWeekLow"), year("fiftyTwoWeekHigh"), meta.optLong("regularMarketTime") + meta.optLong("gmtoffset"))
}

/** Joins short candles into longer ones until no more than [max] are left, so each stays readable. */
fun List<Candle>.merged(step: Long, max: Int = 60): List<Candle> {
    if (step >= 86_400) return this
    val end = last()
    // At the close Yahoo repeats the last price as a point of its own, which would be an empty candle.
    if (size > 1 && end.high == end.low) return dropLast(1).endingAt(end.close).merged(step, max)
    if (size <= max) return this
    val start = first().time / 900 * 900 // whole quarter hours, so candles start at 14:30 and not 14:37
    val groups = listOf(2, 3, 6, 12, 24).map { n -> groupBy { (it.time - start) / (step * n) }.values }
    return (groups.firstOrNull { it.size <= max } ?: groups.last()).map { g ->
        Candle(g.first().time, g.first().open, g.maxOf { it.high }, g.minOf { it.low }, g.last().close)
    }
}

/** Ends the chart exactly at the price shown above it. */
fun List<Candle>.endingAt(price: Double) =
    if (isEmpty()) this else dropLast(1) + last().let { it.copy(high = maxOf(it.high, price), low = minOf(it.low, price), close = price) }

fun parseSearch(json: String): List<Hit> =
    JSONObject(json).getJSONArray("quotes").objects()
        .filter { it.optString("quoteType") in setOf("EQUITY", "ETF", "CRYPTOCURRENCY", "MUTUALFUND") && it.has("symbol") }
        .map {
            val symbol = it.getString("symbol")
            val name = it.optString("longname").ifEmpty { it.optString("shortname") }.ifEmpty { symbol }
            val crypto = it.getString("quoteType") == "CRYPTOCURRENCY"
            Hit(symbol, if (crypto) name.removeSuffix(" USD") else name, crypto, it.optString("exchDisp"))
        }
