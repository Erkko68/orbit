package com.orbit.app.core

import platform.Foundation.NSDecimalNumber
import platform.Foundation.NSLocale
import platform.Foundation.NSNumberFormatter
import platform.Foundation.NSNumberFormatterCurrencyStyle
import platform.Foundation.currentLocale
import platform.Foundation.NSLocaleCurrencyCode
import com.orbit.app.domain.model.SpaceCurrency

actual fun deviceMoneyLocale(): MoneyLocale = NSNumberFormatter().let {
    it.locale = NSLocale.currentLocale
    MoneyLocale(requireNotNull(it.decimalSeparator), requireNotNull(it.groupingSeparator))
}

actual fun deviceCurrency(): SpaceCurrency =
    (NSLocale.currentLocale.objectForKey(NSLocaleCurrencyCode) as? String)?.let(SpaceCurrency::of) ?: SpaceCurrency.EUR

actual fun currencyName(currency: SpaceCurrency): String =
    NSLocale.currentLocale.displayNameForKey(NSLocaleCurrencyCode, currency.code) ?: currency.code

actual fun formatEuro(cents: Long): String = formatMoney(cents, SpaceCurrency.EUR)

actual fun formatMoney(amount: Long, currency: SpaceCurrency): String {
    val decimal =
        NSDecimalNumber(string = amount.toString()).decimalNumberByDividingBy(NSDecimalNumber(string = currency.factor.toString()))
    return requireNotNull(NSNumberFormatter().apply {
        locale = NSLocale.currentLocale
        numberStyle = NSNumberFormatterCurrencyStyle
        currencyCode = currency.code
        minimumFractionDigits = currency.decimals.toULong()
        maximumFractionDigits = currency.decimals.toULong()
    }.stringFromNumber(decimal))
}
