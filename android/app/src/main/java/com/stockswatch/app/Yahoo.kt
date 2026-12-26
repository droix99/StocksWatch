package com.stockswatch.app

import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder

data class Hit(val symbol: String, val name: String, val crypto: Boolean, val exchange: String)
/** [time] is in seconds. */
data class Candle(val time: Long, val open: Double, val high: Double, val low: Double, val close: Double)
data class Quote(
    val currency: String, val price: Double, val changePct: Double, val candles: List<Candle>,
    val yearLow: Double? = null, val yearHigh: Double? = null,
    /** When the price was set, in seconds of the exchange's own clock, so that dividing by a day gives the trading day. */
    val time: Long = 0,
    val source: String = Yahoo.NAME,
    /** The last price before the first candle. */
    val before: Double? = null,
) {
    val closes get() = candles.map { it.close }

    /** Starts the chart at the last price of the old year. Crypto never closes, so there it is the first price of the new one. */
    fun sinceNewYear(crypto: Boolean): Quote {
        val start = (if (crypto) candles.firstOrNull()?.open else before) ?: return this
        fun flat(time: Long, price: Double) = Candle(time, price, price, price, price)
        val first = candles.firstOrNull() ?: flat(time, price) // no trading yet in the new year
        return copy(candles = listOf(flat(first.time - DAY, start), first) + candles.drop(1))
    }
}

/** [step] is the time between two candles in seconds. */
enum class Range(val label: Int, val query: String, val step: Long) {
    Hours(R.string.range_hours, "range=1d&interval=1m", 60),
    Day(R.string.range_day, "range=1d&interval=5m", 300),
    Week(R.string.range_week, "range=5d&interval=30m", 1800),
    Month(R.string.range_month, "range=1mo&interval=1d", 86_400),
    Quarter(R.string.range_quarter, "range=3mo&interval=1d", 86_400),
    Ytd(R.string.range_ytd, "range=ytd&interval=1d", 86_400),
    Year(R.string.range_year, "range=1y&interval=1wk", 604_800),
    Years(R.string.range_years, "range=5y&interval=1wk", 604_800),
    All(R.string.range_all, "range=max&interval=1mo", 2_592_000),
}

// shortcut: unofficial Yahoo Finance endpoint without a key or guarantee, move to a licensed feed before a commercial release
object Yahoo {
    const val NAME = "Yahoo Finance"
    const val HOME = "https://finance.yahoo.com/"
    private val hosts = listOf("query1", "query2")

    suspend fun latest(symbol: String, crypto: Boolean) = load(symbol, crypto, if (crypto) DAY else null, "range=1d&interval=15m")

    suspend fun chart(symbol: String, crypto: Boolean, range: Range) = load(symbol, crypto, if (range == Range.Hours) 14_400 else if (crypto && range == Range.Day) DAY else null, range.query).let { if (range == Range.Ytd) it.sinceNewYear(crypto) else it }

    /** Keeps the [last] seconds. */
    private suspend fun load(symbol: String, crypto: Boolean, last: Long?, dayQuery: String): Quote {
        // The day of crypto starts at UTC midnight, so the last hours need 2 days.
        val query = if (last != null && crypto) dayQuery.replace("range=1d", "range=2d") else dayQuery
        return parseChart(get("/v8/finance/chart/${enc(symbol)}?$query"), lastSeconds = last)
    }

    suspend fun search(text: String): List<Hit> =
        parseSearch(get("/v1/finance/search?q=${enc(text)}&quotesCount=15&newsCount=0"))

    fun newsUrl(symbol: String) = "${HOME}quote/${enc(symbol)}/news/"

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private suspend fun get(path: String): String {
        var error: IOException? = null
        for (host in hosts) {
            try {
                return httpGet("https://$host.finance.yahoo.com$path")
            } catch (e: IOException) {
                error = e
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
    val from = lastSeconds?.let { meta.getLong("regularMarketTime") - it } ?: Long.MIN_VALUE // times before 1970 are negative
    val points = (0 until minOf(times?.length() ?: 0, closes?.length() ?: 0))
        .filter { !closes!!.isNull(it) && closes.getDouble(it) > 0 && times!!.getLong(it) >= from } // very cheap coins start with zeros
        .map { i ->
            val close = closes!!.getDouble(i)
            fun at(key: String) = prices.optJSONArray(key)?.optDouble(i)?.takeIf { it.isFinite() && it > 0 } ?: close
            Candle(times!!.getLong(i), at("open") * unit, at("high") * unit, at("low") * unit, close * unit)
        }
    fun year(key: String) = meta.optDouble(key).takeIf { it.isFinite() }?.times(unit)
    val before = meta.optDouble("chartPreviousClose")
    val pct = meta.optDouble("regularMarketChangePercent", (price / before - 1) * 100)
    return Quote(hundredths[raw] ?: raw, price * unit, if (pct.isFinite()) pct else 0.0, points, year("fiftyTwoWeekLow"), year("fiftyTwoWeekHigh"), meta.optLong("regularMarketTime") + meta.optLong("gmtoffset"), before = before.takeIf { it.isFinite() }?.times(unit))
}

/** Joins short candles into longer ones until no more than [max] are left, so each stays readable. */
fun List<Candle>.merged(step: Long, max: Int = 60): List<Candle> {
    if (step >= 86_400) return chunked((size + max - 1) / max).map { it.joined() } // days without trading leave gaps, so by count and not by time
    val end = last()
    // At the close Yahoo repeats the last price as a point of its own, which would be an empty candle.
    // A single minute can well be empty.
    if (step >= 300 && size > 1 && end.high == end.low) return dropLast(1).endingAt(end.close).merged(step, max)
    if (size <= max) return this
    val start = first().time / 900 * 900 // whole quarter hours, so candles start at 14:30 and not 14:37
    val groups = (if (step == 60L) listOf(5) else listOf(2, 3, 6, 12, 24)).map { n -> groupBy { (it.time - start) / (step * n) }.values }
    return (groups.firstOrNull { it.size <= max } ?: groups.last()).map { it.joined() }
}

private fun List<Candle>.joined() = Candle(first().time, first().open, maxOf { it.high }, minOf { it.low }, last().close)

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
