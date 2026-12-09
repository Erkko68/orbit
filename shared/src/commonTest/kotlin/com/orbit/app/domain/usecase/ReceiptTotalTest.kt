package com.orbit.app.domain.usecase

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ReceiptTotalTest {
    private fun total(vararg lines: String, decimals: Int = 2) = findReceiptTotal(lines.toList(), decimals)

    @Test
    fun readsTheTotalInSpanishCatalanAndEnglish() {
        assertEquals(1240L, total("MERCADONA", "TOTAL 12,40"))
        assertEquals(1240L, total("TOTAL A PAGAR 12,40 €"))
        assertEquals(1240L, total("IMPORT TOTAL: 12,40"))
        assertEquals(1240L, total("Total: 12.40 €"))
        assertEquals(1240L, total("Amount due 12.40"))
    }

    @Test
    fun readsGroupedThousandsWithEitherSeparator() {
        assertEquals(123456L, total("TOTAL 1.234,56"))
        assertEquals(123456L, total("TOTAL 1,234.56 €"))
        assertEquals(123456789L, total("TOTAL 1.234.567,89"))
    }

    @Test
    fun prefersTheTotalOverTheSubtotalTheChangeAndWhatWasHandedOver() {
        val lines = arrayOf(
            "SUBTOTAL 10,00", "IVA 21% 2,10", "TOTAL 12,10", "ENTREGADO 20,00", "CAMBIO 7,90",
        )
        assertEquals(1210L, total(*lines))
    }

    @Test
    fun doesNotTakeWhatWasPaidWithOrHandedOverForTheTotal() {
        assertEquals(1240L, total("TOTAL 12,40", "TOTAL EFECTIVO 20,00"))
        assertEquals(1240L, total("TOTAL PAGADO 20,00", "TOTAL 12,40"))
        assertEquals(1240L, total("Total 12.40", "Total card 12.40 paid", "Cash received 20.00"))
        assertEquals(1240L, total("TOTAL 12,40", "TOTAL TARGETA 12,40", "TOTAL REBUT 20,00"))
    }

    @Test
    fun takesTheLargestWhenSeveralLinesSayTotal() {
        assertEquals(1210L, total("TOTAL IVA 2,10", "TOTAL 12,10"))
    }

    @Test
    fun readsATotalWhoseAmountIsOnTheNextLine() {
        assertEquals(1240L, total("TOTAL", "12,40 €"))
    }

    @Test
    fun doesNotTakeTheNextLineWhenItIsText() {
        assertNull(total("TOTAL", "GRACIAS POR SU VISITA"))
    }

    @Test
    fun ignoresDatesPhonesAndCountsOnATotalLine() {
        assertEquals(1240L, total("TOTAL 3 ARTICULOS 12,40"))
        assertNull(total("TOTAL 12/03/2024"))
        assertNull(total("TOTAL 12.03.24"))
        assertNull(total("TOTAL 93.123.45.67"))
    }

    @Test
    fun doesNotGuessWithoutATotalWord() {
        assertNull(total("PAN 1,20", "LECHE 0,95", "2,15"))
        assertNull(total())
    }

    @Test
    fun doesNotTakeAZeroTotal() {
        assertNull(total("TOTAL 0,00"))
    }

    @Test
    fun followsTheCurrencysDecimals() {
        assertEquals(1234L, total("TOTAL 1.234", decimals = 0))
        assertEquals(12L, total("TOTAL 12", decimals = 0))
        assertEquals(12400L, total("TOTAL 12,400", decimals = 3))
        assertNull(total("TOTAL 12", decimals = 2))
    }

    @Test
    fun rejectsAnAmountTooBigToHold() {
        assertNull(total("TOTAL 99999999999999999999,99"))
    }

    @Test
    fun readsTheMerchantFromTheFirstLinesAndSkipsNumbers() {
        assertEquals("MERCADONA S.A.", findReceiptMerchant(listOf("MERCADONA S.A.", "C/ MAYOR 4", "TOTAL 12,40")))
        assertEquals("Bar Pepe", findReceiptMerchant(listOf("", "93 123 45 67", "28/11/2026 14:02", "Bar Pepe")))
    }

    @Test
    fun hasNoMerchantWhenNoLineLooksLikeAName() {
        assertNull(findReceiptMerchant(listOf("12,40", "93 123 45 67", "--")))
        assertNull(findReceiptMerchant(emptyList()))
    }

    @Test
    fun keepsTheMerchantWithinTheTitleLimit() {
        val long = "A".repeat(300)
        assertEquals(120, findReceiptMerchant(listOf(long))?.length)
    }
}
