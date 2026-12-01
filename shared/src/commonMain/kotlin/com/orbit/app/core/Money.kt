package com.orbit.app.core

import com.orbit.app.domain.model.SpaceCurrency

/** Regional separators come from the device, independently of the app's translated language. */
data class MoneyLocale(val decimal: String, val grouping: String)

expect fun deviceMoneyLocale(): MoneyLocale

/** Euros until space currencies arrive (#111). Native formatters receive exact decimals, never Double. */
expect fun formatEuro(cents: Long): String

expect fun deviceCurrency(): SpaceCurrency
expect fun currencyName(currency: SpaceCurrency): String
expect fun formatMoney(amount: Long, currency: SpaceCurrency): String

const val EURO = "€"

/** Whether the device writes the euro sign before an amount (€12.40) or after it (12,40 €), as [formatEuro] does. */
fun euroBeforeAmount(formatted: String = formatEuro(0)): Boolean = formatted.trimStart().startsWith(EURO)

/** Plain editing value, without currency or grouping, so it can be safely edited and parsed again. */
fun moneyInput(cents: Long, locale: MoneyLocale, decimals: Int = 2): String {
    require(cents >= 0)
    require(decimals in 0..4)
    val factor = moneyFactor(decimals)
    return if (decimals == 0) cents.toString() else
        "${cents / factor}${locale.decimal}${(cents % factor).toString().padStart(decimals, '0')}"
}

private fun moneyFactor(decimals: Int): Long = when (decimals) {
    0 -> 1L
    1 -> 10L
    2 -> 100L
    3 -> 1000L
    4 -> 10000L
    else -> error("Invalid monetary precision")
}

/** What a money field lets through while typing: digits and the separators, nothing else. [parseMoney] checks the rest. */
fun isMoneyInput(text: String): Boolean = text.all { it in '0'..'9' || it == ',' || it == '.' }

/** Rejects malformed grouping, fractions of a cent, signs and overflow rather than rounding money. */
fun parseMoney(text: String, locale: MoneyLocale, decimals: Int = 2): Long? {
    require(decimals in 0..4)
    val parts = text.trim().split(locale.decimal)
    if (parts.size > 2) return null
    val whole = parts[0]
    val groups = if (locale.grouping.isNotEmpty()) whole.split(locale.grouping) else listOf(whole)
    if (groups.size > 1 && (groups.first().length !in 1..3 || groups.drop(1).any { it.length != 3 })) return null
    val digits = groups.joinToString("")
    val fraction = parts.getOrNull(1).orEmpty()
    if (digits.isEmpty() || digits.any { it.digitToIntOrNull() == null } || fraction.length > decimals || fraction.any { it.digitToIntOrNull() == null }) return null
    return (digits + fraction.padEnd(decimals, '0')).map { it.digitToInt() }.joinToString("").toLongOrNull()
}
