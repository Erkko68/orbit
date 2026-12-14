package com.orbit.app.feature.expense.receipt

import com.orbit.app.core.MoneyLocale
import com.orbit.app.domain.model.ReceiptItem
import com.orbit.app.domain.model.ReceiptReading
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ReceiptDraftTest {
    private val locale = MoneyLocale(",", ".")
    private val everyone = setOf("ana", "bea")
    private val bread = ReceiptLine(1, "Bread", 1, 120)
    private val discount = ReceiptLine(2, "Discount", 1, -20)
    private val receipt = ReceiptDraft(lines = listOf(bread, discount))

    private fun ReceiptDraft.save() = saveLine(locale, 2)

    private fun canSave(line: ReceiptLineDraft) = line.canSave(locale, 2)

    @Test
    fun addsUpItsLinesWithTheDiscounts() {
        assertEquals(100L, receipt.total)
        assertEquals(0L, ReceiptDraft().total)
    }

    @Test
    fun aScanGoesFromTheSheetToItsLines() {
        val choosing = receipt.copy(failure = ReceiptScanFailure.FAILED).choosePhoto()
        assertEquals(receipt.copy(choosing = true), choosing)
        assertEquals(receipt, choosing.closePhoto())

        val scanning = choosing.startScan()
        assertEquals(receipt.copy(scanning = true), scanning)
        val reading = ReceiptReading("Shop", 500, listOf(ReceiptItem("Milk", 2, 300), ReceiptItem("Eggs", 1, 200)))
        val read = scanning.addLine().withReading(reading, foundText = true)
        assertEquals(ReceiptDraft(listOf(ReceiptLine(1, "Milk", 2, 300), ReceiptLine(2, "Eggs", 1, 200))), read)
    }

    @Test
    fun saysWhyAScanFilledNothingIn() {
        val scanning = receipt.startScan()
        val nothing = ReceiptReading(null, null, emptyList())

        // The photo could not be read: the lines stay.
        assertEquals(receipt.copy(failure = ReceiptScanFailure.FAILED), scanning.withReading(null, foundText = false))
        assertEquals(ReceiptDraft(failure = ReceiptScanFailure.NO_TEXT), scanning.withReading(nothing, foundText = false))
        assertEquals(ReceiptDraft(failure = ReceiptScanFailure.NO_TOTAL), scanning.withReading(nothing, foundText = true))
        assertEquals(receipt.copy(failure = ReceiptScanFailure.NO_CAMERA), receipt.choosePhoto().withFailure(ReceiptScanFailure.NO_CAMERA))
    }

    @Test
    fun opensALineAsItWouldBeTyped() {
        assertEquals(ReceiptLineDraft(1, "Bread", "1,20"), receipt.openLine(1, locale, 2).line)
        assertEquals("0,20", receipt.openLine(2, locale, 2).line?.amount)
        assertEquals("120", receipt.openLine(1, locale, 0).line?.amount)
        assertSame(receipt, receipt.openLine(99, locale, 2))
        assertEquals(receipt, receipt.openLine(1, locale, 2).closeLine())
    }

    @Test
    fun changesTheLineItOpenedAndKeepsADiscountOne() {
        val changed = receipt.openLine(1, locale, 2).withLineName(" Rye bread ").withLineAmount("2,40").withLineQuantity(2).save()
        assertEquals(receipt.copy(lines = listOf(ReceiptLine(1, "Rye bread", 2, 240), discount)), changed)

        assertEquals(-50L, receipt.openLine(2, locale, 2).withLineAmount("0,50").save().lines.last().amount)
    }

    @Test
    fun aNewLineJoinsTheEnd() {
        val added = receipt.addLine().withLineName("Bag").withLineAmount("0,15").save()
        assertEquals(listOf(bread, discount, ReceiptLine(3, "Bag", 1, 15)), added.lines)
        assertNull(added.line)
        assertEquals(1, ReceiptDraft().addLine().withLineName("Bag").withLineAmount("1").save().lines.single().id)
    }

    @Test
    fun removesTheOpenLine() {
        assertEquals(ReceiptDraft(listOf(discount)), receipt.openLine(1, locale, 2).removeLine())
    }

    @Test
    fun keepsTheSheetOpenUntilTheLineIsComplete() {
        val line = ReceiptLineDraft(name = "Bag", amount = "0,15")
        assertTrue(canSave(line))
        for (bad in listOf(
            line.copy(name = " "), line.copy(amount = ""), line.copy(amount = "0"), line.copy(quantity = 0),
            line.copy(members = emptySet()),
        )) {
            assertFalse(canSave(bad), "$bad")
            val draft = receipt.copy(line = bad)
            assertSame(draft, draft.save())
        }
        assertSame(receipt, receipt.save())
    }

    @Test
    fun anAmountTakesOnlyWhatItCanHold() {
        val open = receipt.openLine(1, locale, 2)
        assertSame(open, open.withLineAmount("1x"))
        assertEquals(receipt, receipt.withLineAmount("1"))
    }

    @Test
    fun aLineIsEveryonesUntilSomeoneIsLeftOut() {
        val open = receipt.openLine(1, locale, 2)
        val without = open.withLineMemberToggled("bea", everyone)
        assertEquals(setOf("ana"), without.line?.members)
        assertEquals(setOf("ana"), without.save().lines.first().members)
        // All of them again is everyone, whoever joins the split later.
        assertNull(without.withLineMemberToggled("bea", everyone).line?.members)
        assertSame(receipt, receipt.withLineMemberToggled("bea", everyone))
    }
}
