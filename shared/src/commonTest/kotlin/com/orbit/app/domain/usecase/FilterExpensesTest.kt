package com.orbit.app.domain.usecase

import com.orbit.app.domain.model.Expense
import com.orbit.app.domain.model.ExpenseKind
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

class FilterExpensesTest {
    private fun entry(
        id: String,
        date: String,
        payer: String = "ana",
        split: Map<String, Long> = mapOf("bea" to 100L)
    ) =
        Expense(id, id, payer, split, LocalDate.parse(date), "creator", Instant.parse("2026-01-01T00:00:00Z"))

    @Test
    fun includesPayerDebtorAndSelectedZeroShareButNotJustTheCreator() {
        val entries = listOf(
            entry("payer", "2026-12-01", "ana"),
            entry("share", "2026-12-02", "bea", mapOf("ana" to 100L)),
            entry("zero", "2026-12-03", "bea").copy(customAllocation = mapOf("bea" to false, "ana" to true)),
            entry("other", "2026-12-04", "bea"),
        )
        assertEquals(listOf("payer", "share", "zero"), filterExpenses(entries, "ana").map { it.id })
        assertEquals(emptyList(), filterExpenses(entries, "creator"))
        assertEquals(entries, filterExpenses(entries, null))
    }

    @Test
    fun reimbursementsBelongToBothThePayerAndTheRecipient() {
        val paid = entry("paid", "2026-12-31").copy(kind = ExpenseKind.SETTLEMENT)
        val entries = listOf(paid)
        assertEquals(listOf(paid), filterExpenses(entries, "ana"))
        assertEquals(listOf(paid), filterExpenses(entries, "bea"))
        assertEquals(emptyList(), filterExpenses(entries, "cam"))
    }
}
