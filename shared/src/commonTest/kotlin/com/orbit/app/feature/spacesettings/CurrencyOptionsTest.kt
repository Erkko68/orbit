package com.orbit.app.feature.spacesettings

import com.orbit.app.core.currencyName
import com.orbit.app.domain.model.SpaceCurrency
import com.orbit.app.feature.spacesettings.currency.currencyOptions
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CurrencyOptionsTest {
    @Test
    fun emptySearchStartsWithFourShortcutsAndKeepsTheWholeCatalogOnce() {
        for (query in listOf("", "  ")) {
            val codes = currencyOptions(query).map { it.currency.code }
            assertEquals(listOf("EUR", "USD", "GBP", "JPY"), codes.take(4))
            assertEquals(SpaceCurrency.all.map { it.code }.toSet(), codes.toSet())
            assertEquals(codes.size, codes.distinct().size)
            assertEquals(codes.drop(4).sorted(), codes.drop(4))
        }
    }

    @Test
    fun searchShowsOnlyMatchesIncludingShortcutsWithoutDuplicates() {
        assertEquals(listOf("USD"), currencyOptions(" usd ").map { it.currency.code })
        assertEquals(listOf("JPY"), currencyOptions("jpy").map { it.currency.code })
        val name = currencyName(SpaceCurrency.EUR)
        assertTrue(currencyOptions(name).any { it.currency == SpaceCurrency.EUR })
        assertTrue(currencyOptions("no matching currency").isEmpty())
    }
}
