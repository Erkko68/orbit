package com.orbit.app.domain.usecase

import com.orbit.app.domain.model.ReceiptItem
import com.orbit.app.domain.model.ReceiptReading
import com.orbit.app.domain.model.RecognisedLine
import kotlin.math.PI
import kotlin.math.tan
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ReadReceiptTest {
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

    // A receipt as ML Kit reads it: the names column and the prices column come back as separate blocks, so the
    // lines arrive column by column, not row by row. [rows] are what the paper prints, name then price.
    private fun columns(vararg rows: Pair<String, String?>, tilt: Float = 0f): List<RecognisedLine> {
        val slope = tan(tilt * PI / 180).toFloat()
        fun line(text: String, row: Int, left: Float, right: Float): RecognisedLine {
            val top = row * 30f + left * slope
            return RecognisedLine(text, left, top, right, top + 20f + (right - left) * slope, tilt)
        }
        val names = rows.mapIndexed { row, (name, _) -> line(name, row, 10f, 200f) }
        val prices = rows.mapIndexedNotNull { row, (_, price) -> price?.let { line(it, row, 300f, 360f) } }
        return names + prices
    }

    @Test
    fun putsTheNamesAndPricesColumnsBackIntoRows() {
        val lines = columns("MERCADONA S.A." to null, "PAN" to "1,20", "LECHE" to "0,95", "TOTAL" to "2,15")
        assertEquals(listOf("MERCADONA S.A.", "PAN 1,20", "LECHE 0,95", "TOTAL 2,15"), receiptRows(lines))
    }

    @Test
    fun keepsRowsTogetherOnATiltedPhoto() {
        val lines = columns("PAN" to "1,20", "LECHE" to "0,95", "TOTAL" to "2,15", tilt = 6f)
        assertEquals(listOf("PAN 1,20", "LECHE 0,95", "TOTAL 2,15"), receiptRows(lines))
    }

    @Test
    fun readsAMercadonaTicketInSpanish() {
        val reading = readReceipt(
            columns(
                "MERCADONA, S.A." to null,
                "C/ MAJOR 12 LLEIDA" to null,
                "FACTURA SIMPLIFICADA: 2345-011-123456" to null,
                "2 LECHE ENTERA" to "1,98",
                "PAN DE BARRA" to "0,60",
                "PLATANO" to null,
                "0,560 kg x 2,99 €/kg" to "1,67",
                "TOTAL (€)" to "4,25",
                "TARJETA BANCARIA" to "4,25",
                "IVA 10% BASE 3,86" to "0,39",
            ),
            decimals = 2,
        )
        assertEquals("MERCADONA, S.A.", reading.merchant)
        assertEquals(425L, reading.total)
        assertEquals(
            listOf(
                ReceiptItem("LECHE ENTERA", 2, 198),
                ReceiptItem("PAN DE BARRA", 1, 60),
                ReceiptItem("PLATANO", 1, 167),
            ),
            reading.items,
        )
        assertEquals(reading.total, reading.items.sumOf { it.amount })
    }

    @Test
    fun readsACatalanTicketWithADiscount() {
        val reading = readReceipt(
            columns(
                "FORN DE PA CAL JOAN" to null,
                "COCA DE RECAPTE" to "6,50",
                "ENSAÏMADA x2" to "3,00",
                "DESCOMPTE 2a UNITAT" to "-0,75",
                "TOTAL A PAGAR" to "8,75",
                "EFECTIU" to "10,00",
                "CANVI" to "1,25",
            ),
            decimals = 2,
        )
        assertEquals(875L, reading.total)
        assertEquals(
            listOf(
                ReceiptItem("COCA DE RECAPTE", 1, 650),
                ReceiptItem("ENSAÏMADA", 2, 300),
                ReceiptItem("DESCOMPTE 2a UNITAT", 1, -75),
            ),
            reading.items,
        )
        assertEquals(reading.total, reading.items.sumOf { it.amount })
    }

    @Test
    fun readsAnEnglishReceiptAndLeavesTheSubtotalAndTaxOut() {
        val reading = readReceipt(
            columns(
                "CORNER CAFE" to null,
                "Flat white" to "3.20",
                "2 x Croissant" to "5.00",
                "Subtotal" to "8.20",
                "VAT 20%" to "1.37",
                "Total" to "8.20",
                "Card" to "8.20",
            ),
            decimals = 2,
        )
        assertEquals(820L, reading.total)
        assertEquals(listOf(ReceiptItem("Flat white", 1, 320), ReceiptItem("Croissant", 2, 500)), reading.items)
    }

    @Test
    fun takesTheLinesOfAReceiptWithoutATotalButNotThePayment() {
        val items = findReceiptItems(listOf("BAR PEPE", "CAFE 1,40", "CASHEWS 2,10", "EFECTIVO 5,00"), decimals = 2)
        assertEquals(listOf(ReceiptItem("CAFE", 1, 140), ReceiptItem("CASHEWS", 1, 210)), items)
    }

    @Test
    fun doesNotTakeACountWithDecimalsOrAHugeNumberForTheQuantity() {
        val items = findReceiptItems(listOf("1234 TORNILLOS 3,00", "AGUA 1,5 L 0,80"), decimals = 2)
        assertEquals(listOf(ReceiptItem("TORNILLOS", 1, 300), ReceiptItem("AGUA", 1, 80)), items)
    }

    @Test
    fun readsNothingFromNoLines() {
        assertEquals(ReceiptReading(null, null, emptyList()), readReceipt(emptyList(), 2))
    }
}
