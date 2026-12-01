package com.orbit.app.core

import com.orbit.app.domain.model.currencyDecimals
import java.math.BigDecimal
import java.text.DecimalFormatSymbols
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale

actual fun deviceMoneyLocale(): MoneyLocale = DecimalFormatSymbols.getInstance(Locale.getDefault()).let {
    MoneyLocale(it.decimalSeparator.toString(), it.groupingSeparator.toString())
}

/** A code newer than the device's currency data (XCG, ZWG on an old Android) is written as the code. */
private fun currencyOf(code: String): Currency? = runCatching { Currency.getInstance(code) }.getOrNull()

actual fun formatMoney(amount: Long, currency: String): String {
    val decimals = currencyDecimals(currency)
    val known = currencyOf(currency)
    return NumberFormat.getCurrencyInstance(Locale.getDefault()).apply {
        if (known != null) this.currency = known
        else (this as java.text.DecimalFormat).decimalFormatSymbols =
            decimalFormatSymbols.apply { currencySymbol = currency }
        minimumFractionDigits = decimals
        maximumFractionDigits = decimals
    }.format(BigDecimal.valueOf(amount, decimals))
}

actual fun currencyName(currency: String): String =
    currencyOf(currency)?.getDisplayName(Locale.getDefault()) ?: currency

/** A locale without a country, such as plain "en", has no currency. */
internal actual fun regionCurrency(): String? = runCatching { Currency.getInstance(Locale.getDefault()).currencyCode }.getOrNull()
