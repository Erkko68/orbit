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
    fun usesTheExpenseDateIncludingBothEndsOfTheMonthAndKeepsOrder() {
        val entries = listOf(
            entry("next", "2027-01-01"), entry("last", "2026-12-31"),
            entry("first", "2026-12-01"), entry("previous", "2026-11-30"), entry("other-year", "2025-12-01"),
        )
        assertEquals(listOf("last", "first"), filterExpenses(entries, LocalDate(2026, 12, 1), null).map { it.id })
        assertEquals(listOf("next"), filterExpenses(entries, LocalDate(2027, 1, 1), null).map { it.id })
        assertEquals(emptyList(), filterExpenses(entries, LocalDate(2027, 2, 1), null))
    }

    @Test
    fun includesPayerDebtorAndSelectedZeroShareButNotJustTheCreator() {
        val entries = listOf(
            entry("payer", "2026-12-01", "ana"),
            entry("share", "2026-12-02", "bea", mapOf("ana" to 100L)),
            entry("zero", "2026-12-03", "bea").copy(customAllocation = mapOf("bea" to false, "ana" to true)),
            entry("other", "2026-12-04", "bea"),
        )
        val month = LocalDate(2026, 12, 1)
        assertEquals(listOf("payer", "share", "zero"), filterExpenses(entries, month, "ana").map { it.id })
        assertEquals(emptyList(), filterExpenses(entries, month, "creator"))
        assertEquals(entries, filterExpenses(entries, month, null))
    }

    @Test
    fun reimbursementsBelongToBothThePayerAndTheRecipientAndRespectTheMonth() {
        val paid = entry("paid", "2026-12-31").copy(kind = ExpenseKind.SETTLEMENT)
        val entries = listOf(paid, paid.copy(id = "next", date = LocalDate(2027, 1, 1)))
        val month = LocalDate(2026, 12, 1)
        assertEquals(listOf(paid), filterExpenses(entries, month, "ana"))
        assertEquals(listOf(paid), filterExpenses(entries, month, "bea"))
        assertEquals(emptyList(), filterExpenses(entries, month, "cam"))
    }
}
