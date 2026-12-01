package com.orbit.app.domain.model

import com.orbit.app.core.MoneyLocale
import com.orbit.app.core.moneyInput
import com.orbit.app.core.parseMoney
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SpaceCurrencyTest {
    @Test
    fun everyCatalogCurrencyRoundTripsExactlyInAllFourRegionalFormats() {
        val locales = listOf(MoneyLocale(".", ","), MoneyLocale(",", "."), MoneyLocale(",", "."), MoneyLocale(",", "."))
        for (currency in SpaceCurrency.all) {
            for (locale in locales) {
                for (value in listOf(0L, 1L, currency.factor, 123456789L, Long.MAX_VALUE)) {
                    assertEquals(
                        value,
                        parseMoney(moneyInput(value, locale, currency.decimals), locale, currency.decimals),
                        currency.code
                    )
                }
            }
        }
    }

    @Test
    fun catalogUsesIsoPrecisionsAndRejectsInventedCodes() {
        assertEquals(0, SpaceCurrency.of("JPY")?.decimals)
        assertEquals(2, SpaceCurrency.EUR.decimals)
        assertEquals(3, SpaceCurrency.of("KWD")?.decimals)
        assertEquals(4, SpaceCurrency.of("CLF")?.decimals)
        assertNull(SpaceCurrency.of("ABC"))
        assertNull(SpaceCurrency.of("eur"))
        assertNull(SpaceCurrency.of("XAU"))
        assertEquals(SpaceCurrency.all.size, SpaceCurrency.all.map { it.code }.distinct().size)
        assertTrue(SpaceCurrency.all.all { it.decimals in setOf(0, 2, 3, 4) })
    }

    @Test
    fun rejectsLossOfPrecisionAndOverflowInsteadOfRoundingOrWrapping() {
        assertNull(rescaleMoney(1050L, 2, 0))
        assertEquals(10L, rescaleMoney(1000L, 2, 0))
        assertEquals(10500L, rescaleMoney(1050L, 2, 3))
        assertNull(rescaleMoney(Long.MAX_VALUE, 2, 3))
        assertNull(rescaleMoney(Long.MIN_VALUE, 2, 3))
        assertEquals(Long.MAX_VALUE, rescaleMoney(Long.MAX_VALUE, 4, 4))
        assertNull(parseMoney("10.5", MoneyLocale(".", ","), 0))
        assertNull(parseMoney("1.2345", MoneyLocale(".", ","), 3))
    }
}
