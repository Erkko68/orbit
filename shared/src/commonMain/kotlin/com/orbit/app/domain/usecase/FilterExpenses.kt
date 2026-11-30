package com.orbit.app.domain.usecase

import com.orbit.app.domain.model.Expense
import kotlinx.datetime.LocalDate

/** Filters only the ledger's presentation, preserving its order. Balances use the complete ledger. */
fun filterExpenses(entries: List<Expense>, month: LocalDate, memberId: String?): List<Expense> =
    entries.filter { entry ->
        entry.date.year == month.year && entry.date.month == month.month &&
                (memberId == null || entry.paidBy == memberId || memberId in entry.split ||
                        entry.customAllocation?.containsKey(memberId) == true)
    }
