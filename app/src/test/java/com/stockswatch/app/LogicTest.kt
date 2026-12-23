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
        fun due(above: Boolean, target: Double, currency: String = "USD", triggered: Boolean = false, fresh: Set<String> = setOf("AAPL")) =
            state.copy(alerts = listOf(Alert(1, "AAPL", above, target, currency, triggered))).dueAlerts(fresh).size
        assertEquals(1, due(true, 200.0))
        assertEquals(0, due(true, 200.01))
        assertEquals(1, due(false, 200.0))
        assertEquals(0, due(false, 199.99))
        assertEquals(1, due(true, 160.0, "EUR"))
        assertEquals(0, due(true, 160.01, "EUR"))
        assertEquals(0, due(true, 1.0, "JPY"))
        assertEquals(0, due(true, 1.0, triggered = true))
        assertEquals(0, due(true, 1.0, fresh = emptySet()))
    }

    @Test fun stateSurvivesJson() {
        val s = state.copy(alerts = listOf(Alert(7, "AAPL", true, 1e-7, "USD", true)), updatedAt = 5, disclaimerSeen = true)
        assertEquals(s, AppState.fromJson(s.toJson()))
    }

    @Test fun dataFromVersion1GetsDefaultIntervals() {
        val old = state.toJson().replace(Regex(""""(appSeconds|backgroundMinutes)":\d+,?"""), "").replace(",}", "}")
        assertTrue("appSeconds" !in old && "backgroundMinutes" !in old)
        assertEquals(state, AppState.fromJson(old))
        val changed = state.copy(appSeconds = 30, backgroundMinutes = 60)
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
        assertEquals(Quote("GBP", 12.0, 20.0, listOf(10.0, 12.0)), pence.copy(changePct = Math.round(pence.changePct).toDouble()))
        val cut = parseChart(chart(""""currency":"USD","regularMarketPrice":1200,"regularMarketTime":100,"regularMarketChangePercent":3.9,"chartPreviousClose":1"""), lastSeconds = 60)
        assertEquals(Quote("USD", 1200.0, 3.9, listOf(1200.0)), cut)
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
        assertEquals("−1.50 %", percent(-1.5, Locale.US))
        assertTrue(money(1234.5, "EUR", Locale.forLanguageTag("sl")).startsWith("1.234,50"))
        assertEquals("0.00000001", plain(1e-8))
    }
}
