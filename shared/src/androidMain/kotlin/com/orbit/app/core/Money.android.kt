package com.orbit.app.core

import java.math.BigDecimal
import java.text.DecimalFormatSymbols
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale
import com.orbit.app.domain.model.SpaceCurrency

actual fun deviceMoneyLocale(): MoneyLocale = DecimalFormatSymbols.getInstance(Locale.getDefault()).let {
    MoneyLocale(it.decimalSeparator.toString(), it.groupingSeparator.toString())
}

actual fun formatEuro(cents: Long): String = formatMoney(cents, SpaceCurrency.EUR)

actual fun deviceCurrency(): SpaceCurrency = try {
    Currency.getInstance(Locale.getDefault())?.currencyCode?.let(SpaceCurrency::of) ?: SpaceCurrency.EUR
} catch (_: IllegalArgumentException) {
    SpaceCurrency.EUR
}

actual fun currencyName(currency: SpaceCurrency): String = try {
    Currency.getInstance(currency.code).getDisplayName(Locale.getDefault())
} catch (_: IllegalArgumentException) {
    currency.code
}

actual fun formatMoney(amount: Long, currency: SpaceCurrency): String =
    NumberFormat.getCurrencyInstance(Locale.getDefault()).apply {
        try {
            this.currency = Currency.getInstance(currency.code)
        } catch (_: IllegalArgumentException) {
            (this as java.text.DecimalFormat).decimalFormatSymbols =
                decimalFormatSymbols.apply { currencySymbol = currency.code }
        }
        minimumFractionDigits = currency.decimals
        maximumFractionDigits = currency.decimals
    }.format(BigDecimal.valueOf(amount, currency.decimals))
