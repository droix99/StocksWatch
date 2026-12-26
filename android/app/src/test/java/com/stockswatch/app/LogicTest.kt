package com.stockswatch.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class LogicTest {
    private val aapl = Asset("AAPL", "Apple", false, "USD", 200.0, 25.0, listOf(1.0, 2.0), qty = 2.0)
    private val sap = Asset("SAP.DE", "SAP", false, "EUR", 100.0, 0.0, emptyList(), qty = 1.0)
    private val rates = mapOf("USD" to 1.0, "EUR" to 1.25)
    private val state = AppState(listOf(aapl, sap), usdRates = rates, display = "EUR")

    @Test fun convertsAndSumsInTheDisplayCurrency() {
        assertEquals(160.0, state.price(aapl)!!, 1e-9)
        assertEquals(420.0, state.total, 1e-9)
        assertEquals(525.0, state.copy(display = "USD").total, 1e-9)
        assertEquals(356.0, state.totalBefore, 1e-9)
        assertNull(state.convert(1.0, "JPY"))
    }

    @Test fun alertsFireOnlyWhenReachedFreshAndArmed() {
        fun due(above: Boolean, target: Double, currency: String = "USD", triggered: Boolean = false, fresh: Map<String, Long> = mapOf("AAPL" to 0L)) =
            state.copy(alerts = listOf(Alert(1, "AAPL", above, target, currency, triggered))).dueAlerts(fresh).size
        assertEquals(1, due(true, 200.0))
        assertEquals(0, due(true, 200.01))
        assertEquals(1, due(false, 200.0))
        assertEquals(0, due(false, 199.99))
        assertEquals(1, due(true, 160.0, "EUR"))
        assertEquals(0, due(true, 160.01, "EUR"))
        assertEquals(0, due(true, 1.0, "JPY"))
        assertEquals(0, due(true, 1.0, triggered = true))
        assertEquals(0, due(true, 1.0, fresh = emptyMap()))
    }

    @Test fun dailyMoveFiresOncePerTradingDay() {
        val day = 86_400L
        val crash = aapl.copy(changePct = -5.0)
        fun due(a: Asset, firedAt: Long, time: Long, pct: Double = 5.0) =
            AppState(listOf(a), listOf(Alert(1, "AAPL", false, pct, "USD", daily = true, firedAt = firedAt))).dueAlerts(mapOf("AAPL" to time)).size
        assertEquals(1, due(crash, 0, 10 * day))
        assertEquals(1, due(crash.copy(changePct = 5.0), 0, 10 * day))
        assertEquals(0, due(crash, 0, 10 * day, pct = 5.1))
        assertEquals(0, due(crash, 10 * day + 100, 10 * day + 900)) // the same session, also all weekend
        assertEquals(1, due(crash, 11 * day - 1, 11 * day))
        val coin = crash.copy(crypto = true)
        assertEquals(0, due(coin, 11 * day - 1, 11 * day)) // midnight is not a new day for a 24 h change
        assertEquals(1, due(coin, 10 * day, 11 * day))
    }

    @Test fun profitUsesTheCurrencyOfThePurchase() {
        val a = aapl.copy(cost = 100.0, costCurrency = "EUR") // 2 pieces, now worth 160 EUR each
        assertEquals(120.0, state.profit(a)!!, 1e-9)
        assertEquals(150.0, state.copy(display = "USD").profit(a)!!, 1e-9)
        assertNull(state.profit(aapl))
        assertNull(state.profit(a.copy(costCurrency = "JPY")))
    }

    @Test fun sharedWalletHasNoAmounts() {
        val s = state.copy(assets = listOf(sap, aapl.copy(cost = 100.0, costCurrency = "EUR")))
        assertEquals("+17.98 % today, +60.00 % since\nAAPL 76%, SAP.DE 24%", walletSummary(s, Locale.US, "today", "since"))
        val many = state.copy(assets = List(7) { sap.copy(symbol = "S$it") })
        assertTrue(walletSummary(many, Locale.US, "today", "since").endsWith("S4 14%, +2"))
    }

    @Test fun importRefusesWhatWouldCrashLater() {
        val good = state.copy(alerts = listOf(Alert(1, "AAPL", true, 5.0, "USD")), appSeconds = 300, appTheme = 2)
        assertEquals(good, AppState.fromFile(good.toJson()))
        val odd = good.copy(assets = listOf(aapl, aapl), alerts = good.alerts + good.alerts + Alert(2, "GONE", true, 5.0, "USD"), appSeconds = 1, backgroundMinutes = 0, appTheme = 9)
        assertEquals(AppState(listOf(aapl), good.alerts, rates, "EUR", appTheme = 2), AppState.fromFile(odd.toJson()))
        listOf(
            "", "photo", "{}", good.toJson().dropLast(20), good.copy(display = "XYZ").toJson(),
            good.copy(assets = listOf(aapl.copy(currency = "??"))).toJson(), good.copy(assets = listOf(aapl.copy(price = 0.0))).toJson(),
            good.copy(assets = listOf(aapl.copy(qty = -1.0))).toJson(), good.toJson().replace("\"qty\":2", "\"qty\":\"NaN\""),
        ).forEach { assertTrue(it, runCatching { AppState.fromFile(it) }.isFailure) }
    }

    @Test fun stateSurvivesJson() {
        val s = state.copy(assets = listOf(aapl.copy(cost = 1.5, costCurrency = "EUR")), alerts = listOf(Alert(7, "AAPL", true, 1e-7, "USD", true, true, 99)), updatedAt = 5, disclaimerSeen = true)
        assertEquals(s, AppState.fromJson(s.toJson()))
    }

    @Test fun dataFromVersion1GetsDefaultIntervals() {
        val old = state.toJson().replace(Regex(""""(appSeconds|backgroundMinutes|candles|appTheme|widgetTheme|hideAmounts|cost|costCurrency|daily|firedAt)":"?[\w.]+"?,?"""), "").replace(",}", "}")
        assertTrue("appSeconds" !in old && "backgroundMinutes" !in old)
        assertEquals(state, AppState.fromJson(old))
        assertEquals(60, AppState.fromJson(state.copy(appSeconds = 30).toJson()).appSeconds)
        val changed = state.copy(appTheme = 2, widgetTheme = 1, appSeconds = 300, backgroundMinutes = 60, candles = true, hideAmounts = true)
        assertEquals(changed, AppState.fromJson(changed.toJson()))
    }

    @Test fun movesAssetsBothWays() {
        val s = AppState(listOf("A", "B", "C").map { aapl.copy(symbol = it) })
        fun order(from: String, to: String) = s.moved(from, to).assets.joinToString("") { it.symbol }
        assertEquals("BCA", order("A", "C"))
        assertEquals("CAB", order("C", "A"))
        assertEquals("ABC", order("A", "gone"))
    }

    private fun chart(meta: String) =
        """{"chart":{"result":[{"meta":{$meta},"timestamp":[0,50,100],"indicators":{"quote":[{"close":[1000,null,1200]}]}}]}}"""

    @Test fun parsesChart() {
        val pence = parseChart(chart(""""currency":"GBp","regularMarketPrice":1200,"regularMarketTime":100,"chartPreviousClose":1000"""))
        assertEquals(Quote("GBP", 12.0, 20.0, listOf(flat(0, 10.0), flat(100, 12.0)), time = 100, before = 10.0), pence.copy(changePct = Math.round(pence.changePct).toDouble()))
        val cut = parseChart(chart(""""currency":"USD","regularMarketPrice":1200,"regularMarketTime":100,"regularMarketChangePercent":3.9,"chartPreviousClose":1"""), lastSeconds = 60)
        assertEquals(Quote("USD", 1200.0, 3.9, listOf(flat(100, 1200.0)), time = 100, before = 1.0), cut)
    }

    private fun flat(time: Long, price: Double) = Candle(time, price, price, price, price)

    @Test fun parsesCandlesInTheMainUnit() {
        val q = parseChart("""{"chart":{"result":[{"meta":{"currency":"GBp","regularMarketPrice":1100,"fiftyTwoWeekLow":900,"fiftyTwoWeekHigh":1300},"timestamp":[5,6],
            "indicators":{"quote":[{"open":[1000,null],"high":[1200,null],"low":[950,null],"close":[1100,null]}]}}]}}""")
        assertEquals(listOf(Candle(5, 10.0, 12.0, 9.5, 11.0)), q.candles)
        assertEquals(9.0 to 13.0, q.yearLow to q.yearHigh)
    }

    @Test fun mergesCandlesWithoutLosingTheExtremes() {
        val day = List(288) { i -> Candle(36_120L + i * 300, i.toDouble(), i + 2.0, i - 2.0, i + 1.0) }
        val merged = day.merged(300)
        assertTrue(merged.size in 30..60)
        assertEquals(day.first().open, merged.first().open, 0.0)
        assertEquals(day.last().close, merged.last().close, 0.0)
        assertEquals(day.maxOf { it.high }, merged.maxOf { it.high }, 0.0)
        assertEquals(day.minOf { it.low }, merged.minOf { it.low }, 0.0)
        assertEquals(day.take(50), day.take(50).merged(300))
        val closing = day.take(50) + flat(99_999, 60.0)
        assertEquals(day.take(50).endingAt(60.0), closing.merged(300))
        assertEquals(listOf(flat(1, 5.0)), listOf(flat(1, 5.0), flat(2, 5.0)).merged(300))
        val hours = List(240) { flat(36_000L + it * 60, if (it < 200) it.toDouble() else 200.0) } // a quiet last hour stays
        assertEquals(List(48) { 36_000L + it * 300 }, hours.merged(60).map { it.time })
        assertEquals(290.0, day.endingAt(290.0).last().let { assertEquals(290.0, it.high, 0.0); it.close }, 0.0)
    }

    @Test fun joinsLongHistoriesByCount() {
        val years = List(345) { i -> Candle(i * 2_592_000L, i + 1.0, i + 3.0, i + 0.5, i + 2.0) }
        val merged = years.merged(Range.All.step)
        assertEquals(58, merged.size)
        assertEquals(Candle(0, 1.0, 8.0, 0.5, 7.0), merged.first())
        assertEquals(years.last().close, merged.last().close, 0.0)
        assertEquals(years.take(53), years.take(53).merged(Range.Year.step))
    }

    @Test fun yearStartsAtTheLastPriceOfTheOldOne() {
        val days = listOf(Candle(10 * DAY, 11.0, 13.0, 10.0, 12.0), Candle(11 * DAY, 12.0, 14.0, 11.0, 13.0))
        val q = Quote("EUR", 13.0, 0.0, days, time = 12 * DAY, before = 10.0)
        assertEquals(listOf(flat(9 * DAY, 10.0)) + days, q.sinceNewYear(false).candles)
        assertEquals(listOf(flat(9 * DAY, 11.0)) + days, q.sinceNewYear(true).candles)
        assertEquals(listOf(10.0, 13.0), q.copy(candles = emptyList()).sinceNewYear(false).closes) // the first of January
    }

    @Test fun skipsPricesOfZeroButNotTheSixties() {
        val json = """{"chart":{"result":[{"meta":{"currency":"USD","regularMarketPrice":3},"timestamp":[-100,-50,2],"indicators":{"quote":[{"open":[0,0,2],"high":[0,2,4],"low":[0,0,1],"close":[0,2,3]}]}}]}}"""
        assertEquals(listOf(flat(-50, 2.0), Candle(2, 2.0, 4.0, 1.0, 3.0)), parseChart(json).candles)
    }

    @Test fun axisStepsAreRound() {
        assertEquals(1000.0, tickStep(46_000.0, 49_000.0), 1e-9)
        assertEquals(0.5, tickStep(188.2, 190.0), 1e-9)
        assertEquals(2e-6, tickStep(1e-6, 8e-6), 1e-12)
    }

    @Test fun parsesSearchAndDropsOtherTypes() {
        val hits = parseSearch("""{"quotes":[{"symbol":"BTC-USD","quoteType":"CRYPTOCURRENCY","longname":"Bitcoin USD","exchDisp":"CCC"},{"symbol":"ES=F","quoteType":"FUTURE"},{"symbol":"X","quoteType":"EQUITY"}]}""")
        assertEquals(listOf(Hit("BTC-USD", "Bitcoin", true, "CCC"), Hit("X", "X", false, "")), hits)
    }

    @Test fun parsesNumbersFromAnyKeyboard() {
        mapOf("0,5" to 0.5, "0.5" to 0.5, "1.234,56" to 1234.56, "1,234.56" to 1234.56, "1,234,567" to 1234567.0, "1 000" to 1000.0, "5." to 5.0, ",5" to 0.5)
            .forEach { (text, value) -> assertEquals(text, value, parseNumber(text)!!, 1e-9) }
        listOf("", ".", "-1", "abc", "1e5").forEach { assertNull(it, parseNumber(it)) }
    }

    @Test fun formatsSmallAndNegativeAmounts() {
        assertEquals("$1,234.50", money(1234.5, "USD", Locale.US))
        assertEquals("$0.00001234", money(0.00001234, "USD", Locale.US))
        assertEquals("+$0.89", signedMoney(0.8914, "USD", Locale.US, 342.0))
        assertEquals("−1.50 %", percent(-1.5, Locale.US))
        assertTrue(money(1234.5, "EUR", Locale.forLanguageTag("sl")).startsWith("1.234,50"))
        assertEquals("0.00000001", plain(1e-8))
    }

    @Test fun onlyKnownCoinsComeFromBinance() {
        assertEquals("BTCUSDT", Binance.pair("BTC-USD"))
        assertEquals("SUIUSDT", Binance.pair("SUI20947-USD"))
        assertNull(Binance.pair("SUI-USD")) // another coin with the same ticker
        assertNull(Binance.pair("BTC-EUR"))
        assertNull(Binance.pair("BTC"))
        val q = parseKlines("""[[1000000,"100.0","130.0","90.0","120.0","5",1299999],[1300000,"120.0","126.0","110.0","125.0","5",1599999]]""")
        assertEquals(125.0, q.price, 1e-9)
        assertEquals(25.0, q.changePct, 1e-9)
        assertEquals(listOf(Candle(1000, 100.0, 130.0, 90.0, 120.0), Candle(1300, 120.0, 126.0, 110.0, 125.0)), q.candles)
        assertEquals("Binance", q.source)
    }

    @Test fun sourceAndTimeSurviveSavingAndAreOptional() {
        val s = state.copy(assets = listOf(aapl.copy(source = "Binance", updatedAt = 5)))
        assertEquals(s, AppState.fromJson(s.toJson()))
        val old = AppState.fromJson(s.toJson().replace(Regex(""","source":"Binance"|"source":"Binance",|,"updatedAt":5|"updatedAt":5,"""), ""))
        assertEquals("Yahoo Finance", old.assets.single().source)
        assertEquals(0L, old.assets.single().updatedAt)
    }

    @Test fun comparesVersionsAsNumbers() {
        assertTrue(isNewer("v1.10", "1.9"))
        assertTrue(isNewer("v2.0", "1.7"))
        assertTrue(isNewer("v1.7.1", "1.7"))
        assertEquals(listOf(false, false, false, false), listOf(isNewer("v1.7", "1.7"), isNewer("v1.7.0", "1.7"), isNewer("v1.6", "1.7"), isNewer("latest", "1.7")))
    }
}
