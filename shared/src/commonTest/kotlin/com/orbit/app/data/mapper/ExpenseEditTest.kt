package com.orbit.app.data.mapper

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ExpenseEditTest {
    private val before = StoredExpense(
        title = "Groceries",
        paidBy = "ana",
        split = mapOf("ana" to 600L, "ben" to 600L),
        date = "2026-11-30",
        customAllocation = mapOf("ana" to true, "ben" to false),
    )

    private fun changed(
        title: String = "Groceries",
        paidBy: String = "ana",
        split: Map<String, Long> = mapOf("ana" to 600L, "ben" to 600L),
        date: LocalDate = LocalDate(2026, 11, 30),
        customAllocation: Map<String, Boolean>? = mapOf("ana" to true, "ben" to false),
        from: StoredExpense = before,
    ) = changedExpenseFields(from, title, paidBy, split, date, customAllocation)

    @Test
    fun anEditThatChangesNothingChangesNoField() {
        assertTrue(changed().isEmpty())
    }

    @Test
    fun onlyTheEditedFieldIsChanged() {
        assertEquals(setOf(ExpenseField.TITLE), changed(title = "Groceries and bins"))
        assertEquals(setOf(ExpenseField.PAID_BY), changed(paidBy = "ben"))
        assertEquals(setOf(ExpenseField.DATE), changed(date = LocalDate(2026, 12, 2)))
    }

    @Test
    fun theSplitAndTheAllocationAlwaysGoTogether() {
        val both = setOf(ExpenseField.SPLIT, ExpenseField.CUSTOM_ALLOCATION)

        assertEquals(both, changed(split = mapOf("ana" to 700L, "ben" to 500L)))
        assertEquals(both, changed(customAllocation = mapOf("ana" to true, "ben" to true)))
        assertEquals(both + ExpenseField.TITLE, changed(title = "Dinner", split = mapOf("ana" to 700L, "ben" to 500L)))
    }

    @Test
    fun severalEditedFieldsAreAllChanged() {
        assertEquals(
            setOf(ExpenseField.TITLE, ExpenseField.DATE),
            changed(title = "Dinner", date = LocalDate(2026, 12, 2)),
        )
    }

    @Test
    fun clearingTheAllocationIsAChange() {
        assertEquals(setOf(ExpenseField.SPLIT, ExpenseField.CUSTOM_ALLOCATION), changed(customAllocation = null))
    }

    @Test
    fun anAllocationThatWasNeverThereStaysUnchangedWhenStillNull() {
        assertTrue(changed(customAllocation = null, from = before.copy(customAllocation = null)).isEmpty())
    }

    @Test
    fun aFieldTheCopyCouldNotReadCountsAsChanged() {
        val unread = changed(from = StoredExpense())

        assertEquals(
            setOf(ExpenseField.TITLE, ExpenseField.PAID_BY, ExpenseField.SPLIT, ExpenseField.DATE, ExpenseField.CUSTOM_ALLOCATION),
            unread,
        )
    }
}
