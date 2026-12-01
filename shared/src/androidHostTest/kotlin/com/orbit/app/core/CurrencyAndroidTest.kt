package com.orbit.app.core

import com.orbit.app.domain.model.SpaceCurrency
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CurrencyAndroidTest {
    @Test
    fun everyBundledCurrencyFormatsWithoutLossInAllFourLocales() {
        val original = Locale.getDefault()
        try {
            for (tag in listOf("en-GB", "es-ES", "ca-ES", "it-IT")) {
                Locale.setDefault(Locale.forLanguageTag(tag))
                for (currency in SpaceCurrency.all) {
                    val raw = 123456L * currency.factor + if (currency.decimals == 0) 0 else 1
                    val text = formatMoney(raw, currency)
                    assertTrue(currencyName(currency).isNotBlank(), currency.code)
                    val number = text.dropWhile { !it.isDigit() }.dropLastWhile { !it.isDigit() }
                    assertEquals(
                        raw,
                        parseMoney(number, deviceMoneyLocale(), currency.decimals),
                        "$tag ${currency.code}: $text"
                    )
                }
            }
        } finally {
            Locale.setDefault(original)
        }
    }

    @Test
    fun regionDeterminesInitialCurrencyWithEurFallback() {
        val original = Locale.getDefault()
        try {
            for ((tag, code) in listOf(
                "en-US" to "USD",
                "ja-JP" to "JPY",
                "ar-KW" to "KWD",
                "it-IT" to "EUR",
                "en" to "EUR"
            )) {
                Locale.setDefault(Locale.forLanguageTag(tag))
                assertEquals(code, deviceCurrency().code)
            }
        } finally {
            Locale.setDefault(original)
        }
    }
}
