package com.orbit.app.domain.usecase

import com.orbit.app.domain.model.Expense

/** Filters only the ledger's presentation, preserving its order. Balances use the complete ledger. */
fun filterExpenses(entries: List<Expense>, memberId: String?): List<Expense> =
    entries.filter { entry ->
        memberId == null || entry.paidBy == memberId || memberId in entry.split ||
                entry.customAllocation?.containsKey(memberId) == true
    }
