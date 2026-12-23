package com.stockswatch.app

import java.math.BigDecimal
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale
import kotlin.math.abs

fun money(amount: Double, currency: String, locale: Locale): String =
    NumberFormat.getCurrencyInstance(locale).apply {
        this.currency = Currency.getInstance(currency)
        val digits = when {
            amount == 0.0 || abs(amount) >= 1 -> 2
            abs(amount) >= 0.01 -> 4
            else -> 8
        }
        minimumFractionDigits = digits
        maximumFractionDigits = digits
    }.format(amount)

/** Always signed, so the direction never depends on color alone. */
fun percent(pct: Double, locale: Locale): String {
    val n = NumberFormat.getNumberInstance(locale).apply { minimumFractionDigits = 2; maximumFractionDigits = 2 }
    return (if (pct < 0) "−" else "+") + n.format(abs(pct)) + " %"
}

fun signedMoney(amount: Double, currency: String, locale: Locale) =
    (if (amount < 0) "−" else "+") + money(abs(amount), currency, locale)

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
