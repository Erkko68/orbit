package com.orbit.app.core

import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MoneyAndroidTest {
    @Test
    fun usesNativeRegionalCurrencyFormattingWithoutLosingLargeCents() {
        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale.ITALY)
            assertEquals(MoneyLocale(",", "."), deviceMoneyLocale())
            assertTrue(formatMoney(1240, "EUR").contains("12,40"))
            assertTrue(formatMoney(1240, "EUR").contains("€"))
            assertTrue(formatMoney(9007199254740993L, "EUR").contains("90.071.992.547.409,93"))
            Locale.setDefault(Locale.US)
            assertEquals(MoneyLocale(".", ","), deviceMoneyLocale())
            assertTrue(formatMoney(1240, "EUR").contains("12.40"))
            assertEquals("¥1,240", formatMoney(1240, "JPY"))
            assertTrue(formatMoney(12400, "KWD").contains("12.400"))
            assertEquals("Euro", currencyName("EUR"))
            assertEquals("ZZZ", currencyName("ZZZ"))
            assertTrue(formatMoney(1240, "ZZZ").contains("ZZZ"))
            assertEquals("USD", deviceCurrency())
            Locale.setDefault(Locale.ENGLISH)
            assertEquals("EUR", deviceCurrency())
        } finally {
            Locale.setDefault(previous)
        }
    }
}
