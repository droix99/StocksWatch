package com.stockswatch.app

import java.math.BigDecimal
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

/** [size] decides the number of decimals, for a small change of a large price. */
fun money(amount: Double, currency: String, locale: Locale, size: Double = amount): String =
    NumberFormat.getCurrencyInstance(locale).apply {
        this.currency = Currency.getInstance(currency)
        val digits = when {
            size == 0.0 || abs(size) >= 1 -> 2
            abs(size) >= 0.01 -> 4
            else -> 8
        }
        minimumFractionDigits = digits
        maximumFractionDigits = digits
    }.format(amount)

/** Always signed, so the direction never depends on color alone. */
fun percent(pct: Double, locale: Locale, digits: Int = 2): String {
    val n = NumberFormat.getNumberInstance(locale).apply { minimumFractionDigits = digits; maximumFractionDigits = digits }
    return (if (pct < 0) "−" else "+") + n.format(abs(pct)) + " %"
}

fun signedMoney(amount: Double, currency: String, locale: Locale, size: Double) =
    (if (amount < 0) "−" else "+") + money(abs(amount), currency, locale, size)

/** The distance between round axis values: 1, 2 or 5 times a power of ten, giving [count] lines or fewer. */
fun tickStep(low: Double, high: Double, count: Int = 5): Double {
    val raw = (high - low) / count
    val power = 10.0.pow(floor(log10(raw)))
    return power * listOf(1, 2, 5, 10).first { it * power >= raw * 0.9999 }
}

fun quantity(q: Double, locale: Locale): String =
    NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 8 }.format(q)

fun plain(q: Double): String = BigDecimal.valueOf(q).stripTrailingZeros().toPlainString()

/** Accepts 1234.5, 1234,5, 1,234.5 and 1.234,5. A single separator is always the decimal one; dialogs show the result. */
fun parseNumber(text: String): Double? {
    val s = text.filterNot { it.isWhitespace() || it == '\'' }
    if (s.isEmpty() || s.any { it !in '0'..'9' && it != '.' && it != ',' }) return null
    val last = s.indexOfLast { it == '.' || it == ',' }
    val single = last >= 0 && s.count { it == s[last] } == 1
    val clean = if (single) s.take(last).filter(Char::isDigit) + "." + s.drop(last + 1) else s.filter(Char::isDigit)
    return clean.toDoubleOrNull()?.takeIf { it.isFinite() }
}

/** What the wallet shares: percentages only, never an amount or a quantity. */
fun walletSummary(s: AppState, locale: Locale, today: String, sinceBuy: String): String {
    val bought = s.holdings.filter { s.profit(it) != null }
    val change = mutableListOf(percent((s.total / s.totalBefore - 1) * 100, locale) + " " + today)
    if (bought.isNotEmpty()) change += percent(bought.sumOf { s.profit(it)!! } / bought.sumOf { s.paid(it)!! } * 100, locale) + " " + sinceBuy
    val whole = NumberFormat.getPercentInstance(locale)
    val sorted = s.holdings.filter { s.value(it) != null }.sortedByDescending { s.value(it) }
    val parts = sorted.take(5).map { ticker(it) + " " + whole.format(s.value(it)!! / s.total) } + listOfNotNull("+${sorted.size - 5}".takeIf { sorted.size > 5 })
    return change.joinToString(", ") + "\n" + parts.joinToString(", ")
}

/** Whether the release [tag], such as "v1.10", is later than the version [own]. */
fun isNewer(tag: String, own: String): Boolean {
    fun parts(s: String): List<Int>? = s.removePrefix("v").split('.').map { it.toIntOrNull() ?: return null }
    val a = parts(tag) ?: return false
    val b = parts(own) ?: return false
    for (i in 0 until maxOf(a.size, b.size)) a.getOrElse(i) { 0 }.compareTo(b.getOrElse(i) { 0 }).let { if (it != 0) return it > 0 }
    return false
}
