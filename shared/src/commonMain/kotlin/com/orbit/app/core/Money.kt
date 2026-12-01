package com.orbit.app.core

import com.orbit.app.domain.model.CURRENCIES
import com.orbit.app.domain.model.DEFAULT_CURRENCY

/** Regional separators come from the device, independently of the app's translated language. */
data class MoneyLocale(val decimal: String, val grouping: String)

expect fun deviceMoneyLocale(): MoneyLocale

/** [amount] in the minor unit of [currency], as the device writes money. Native formatters get exact decimals, never Double. */
expect fun formatMoney(amount: Long, currency: String): String

/** The name of [currency] in the device's language, or its code when the platform does not know it. */
expect fun currencyName(currency: String): String

/** The currency of the device's region, if it has one. */
internal expect fun regionCurrency(): String?

/** What a new space counts in: the region's currency, or euros when the region has none Orbit knows. */
fun deviceCurrency(): String = regionCurrency()?.takeIf { it in CURRENCIES } ?: DEFAULT_CURRENCY

/** The currency's sign when the device writes it before an amount (€12.40), else null. */
fun currencySignBefore(currency: String, formatted: String = formatMoney(0, currency)): String? =
    formatted.takeWhile { !it.isDigit() }.trim().ifEmpty { null }

/** The currency's sign when the device writes it after an amount (12,40 €), else null. */
fun currencySignAfter(currency: String, formatted: String = formatMoney(0, currency)): String? =
    formatted.takeLastWhile { !it.isDigit() }.trim().ifEmpty { null }

/** Plain editing value, without currency or grouping, so it can be safely edited and parsed again. */
fun moneyInput(amount: Long, locale: MoneyLocale, decimals: Int = 2): String {
    require(amount >= 0)
    if (decimals == 0) return amount.toString()
    val digits = amount.toString().padStart(decimals + 1, '0')
    return digits.dropLast(decimals) + locale.decimal + digits.takeLast(decimals)
}

/** What a money field lets through while typing: digits and the separators, nothing else. [parseMoney] checks the rest. */
fun isMoneyInput(text: String): Boolean = text.all { it in '0'..'9' || it == ',' || it == '.' }

/** Rejects malformed grouping, fractions of the minor unit, signs and overflow rather than rounding money. */
fun parseMoney(text: String, locale: MoneyLocale, decimals: Int = 2): Long? {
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

/** How a currency reads in a list: its code and its name, "EUR · Euro". */
fun currencyLabel(currency: String): String = "$currency · ${currencyName(currency)}"

/** [currencies] as key and label, those whose code or name holds [query]. */
fun currencyChoices(currencies: List<String>, query: String): List<Pair<String, String>> =
    currencies.map { it to currencyLabel(it) }.filter { it.second.contains(query.trim(), ignoreCase = true) }
