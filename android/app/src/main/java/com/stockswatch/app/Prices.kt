package com.stockswatch.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

private val io = Dispatchers.IO.limitedParallelism(6)

suspend fun httpGet(url: String): String = withContext(io) {
    val c = URL(url).openConnection() as HttpURLConnection
    try {
        c.connectTimeout = 10_000
        c.readTimeout = 10_000
        c.setRequestProperty("User-Agent", "StocksWatch")
        if (c.responseCode != 200) throw IOException("HTTP ${c.responseCode}")
        c.inputStream.bufferedReader().readText()
    } finally {
        c.disconnect()
    }
}

/** Crypto comes from Binance, everything else and coins that Binance does not have from Yahoo. */
object Prices {
    /** The latest price with a coarse day of prices, light enough to ask for often. */
    suspend fun latest(symbol: String, crypto: Boolean) = either(symbol, crypto, { Binance.latest(it) }) { Yahoo.latest(symbol, crypto) }

    suspend fun chart(symbol: String, crypto: Boolean, range: Range) = either(symbol, crypto, { Binance.chart(it, range) }) { Yahoo.chart(symbol, crypto, range) }

    private suspend fun either(symbol: String, crypto: Boolean, binance: suspend (String) -> Quote, yahoo: suspend () -> Quote): Quote {
        val pair = (if (crypto) Binance.pair(symbol) else null) ?: return yahoo()
        return try {
            binance(pair)
        } catch (_: IOException) { // also when Binance is closed to the country
            yahoo()
        } catch (_: JSONException) {
            yahoo()
        }
    }
}

object Binance {
    const val NAME = "Binance"

    /** Yahoo's names of coins whose price was the same on both sides in December 2026: one ticker can mean two coins. */
    private val coins = (
        "BTC ETH SOL ZEC XRP HYPE32196 BNB ENA NEAR DOGE TRX STRK DIA WLD PUMP36507 UNI7083 PEPE24478 ADA LTC SUI20947 " +
        "XAUT ARB11841 ONDO LINK AVAX RVN BMT AAVE INJ XPL SKY33038 HBAR TLM MEME MON ZIL ASTER36341 FET NOT PAXG " +
        "TRUMP35336 QNT GRAM ALGO XLM BCH OPG SOMI TOWNS CYBER24781 ICP DASH PROM BLUR FIL WBETH MIRA38495 RENDER " +
        "MEGA38770 AERO29270 PLUME ALLO WBTC OP ETHFI VIRTUAL DOT APT21794 SENT38868 PENGU34466 JTO LDO RESOLV TIA CHZ " +
        "SAGA30372 MORPHO34104 MUBARAK NIGHT MAV BONK JOE XEC SHIB KITE JST JUP29210 CKB ARK PORTAL29555 ETC PHA LISTA " +
        "FLUX MANTRA SEI USUAL GALA RAY WIF CFG ATOM CAKE SLP EGLD PREDICT CFX"
        ).split(' ').toSet()

    /** "SUI20947-USD" is SUIUSDT. Null for a coin that is not known to be the same. */
    fun pair(symbol: String): String? {
        val coin = symbol.removeSuffix("-USD")
        return if (coin == symbol || coin !in coins) null else coin.replace(Regex("\\d{4,}$"), "") + "USDT"
    }

    suspend fun latest(pair: String) = parseKlines(candles(pair, "15m", 96))

    suspend fun chart(pair: String, range: Range): Quote {
        val year = parseKlines(candles(pair, "1w", 53))
        val quote = when (range) {
            Range.Hours -> parseKlines(candles(pair, "1m", 240))
            Range.Day -> parseKlines(candles(pair, "5m", 288))
            Range.Week -> parseKlines(candles(pair, "30m", 336))
            Range.Month -> parseKlines(candles(pair, "1d", 30))
            Range.Year -> year
        }
        return quote.copy(yearLow = year.candles.minOf { it.low }, yearHigh = year.candles.maxOf { it.high })
    }

    private suspend fun candles(pair: String, interval: String, count: Int) =
        httpGet("https://data-api.binance.vision/api/v3/klines?symbol=$pair&interval=$interval&limit=$count")
}

// shortcut: a USDT counts as a dollar, which is off by about 0.1 %, convert it if it ever loses its peg
fun parseKlines(json: String): Quote {
    val candles = JSONArray(json).let { all ->
        List(all.length()) { i ->
            val k = all.getJSONArray(i)
            Candle(k.getLong(0) / 1000, k.getString(1).toDouble(), k.getString(2).toDouble(), k.getString(3).toDouble(), k.getString(4).toDouble())
        }
    }
    val last = candles.lastOrNull() ?: throw JSONException("No candles")
    return Quote("USD", last.close, (last.close / candles.first().open - 1) * 100, candles, time = last.time, source = Binance.NAME)
}
