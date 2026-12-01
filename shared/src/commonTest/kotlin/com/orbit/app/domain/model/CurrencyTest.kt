package com.orbit.app.domain.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CurrencyTest {
    @Test
    fun knowsTheDecimalsOfEachCurrency() {
        assertEquals(2, currencyDecimals("EUR"))
        assertEquals(0, currencyDecimals("JPY"))
        assertEquals(3, currencyDecimals("KWD"))
        assertTrue(CURRENCIES.all { it.length == 3 && it.all(Char::isUpperCase) })
        assertEquals(CURRENCIES.size, CURRENCIES.toSet().size)
    }

    @Test
    fun aSpaceChangesOnlyToCurrenciesWithTheSameDecimals() {
        assertTrue("USD" in currenciesLike("EUR"))
        assertTrue("JPY" !in currenciesLike("EUR"))
        assertTrue("KRW" in currenciesLike("JPY"))
        assertTrue(currenciesLike("KWD").all { currencyDecimals(it) == 3 })
    }
}
