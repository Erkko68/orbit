package com.orbit.app.core

import com.orbit.app.domain.model.currencyDecimals
import platform.Foundation.NSDecimalNumber
import platform.Foundation.NSLocale
import platform.Foundation.NSLocaleCurrencyCode
import platform.Foundation.NSNumberFormatter
import platform.Foundation.NSNumberFormatterCurrencyStyle
import platform.Foundation.currentLocale

actual fun deviceMoneyLocale(): MoneyLocale = NSNumberFormatter().let {
    it.locale = NSLocale.currentLocale
    MoneyLocale(requireNotNull(it.decimalSeparator), requireNotNull(it.groupingSeparator))
}

actual fun formatMoney(amount: Long, currency: String): String {
    val decimals = currencyDecimals(currency)
    val decimal = NSDecimalNumber(string = amount.toString()).decimalNumberByMultiplyingByPowerOf10((-decimals).toShort())
    return requireNotNull(NSNumberFormatter().apply {
        locale = NSLocale.currentLocale
        numberStyle = NSNumberFormatterCurrencyStyle
        currencyCode = currency
        minimumFractionDigits = decimals.toULong()
        maximumFractionDigits = decimals.toULong()
    }.stringFromNumber(decimal))
}

actual fun currencyName(currency: String): String =
    NSLocale.currentLocale.displayNameForKey(NSLocaleCurrencyCode, currency) ?: currency

internal actual fun regionCurrency(): String? = NSLocale.currentLocale.objectForKey(NSLocaleCurrencyCode) as? String
