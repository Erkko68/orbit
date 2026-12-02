package com.orbit.app.data.mapper

import kotlinx.datetime.LocalDate

/** The stored fields of an expense that an edit can change, as their field names. */
internal enum class ExpenseField(val path: String) {
    TITLE("title"),
    PAID_BY("paidBy"),
    SPLIT("split"),
    DATE("date"),
    CUSTOM_ALLOCATION("customAllocation"),
}

/**
 * The fields an edit really changes, compared with the expense as [before] this phone has it. An edit writes only
 * these, so two members editing different fields of one expense offline both keep their change (#85): a field the
 * edit rewrote with the value it already had would overwrite what another phone did to it meanwhile. Fields are
 * compared as stored, and a field [before] could not read counts as changed, so the write still sets it. The split and
 * the allocation always go together.
 */
internal fun changedExpenseFields(
    before: StoredExpense,
    title: String,
    paidBy: String,
    split: Map<String, Long>,
    date: LocalDate,
    customAllocation: Map<String, Boolean>?,
): Set<ExpenseField> = buildSet {
    if (before.title != title) add(ExpenseField.TITLE)
    if (before.paidBy != paidBy) add(ExpenseField.PAID_BY)
    if (before.split != split) add(ExpenseField.SPLIT)
    if (before.date != date.toString()) add(ExpenseField.DATE)
    if (before.customAllocation != customAllocation) add(ExpenseField.CUSTOM_ALLOCATION)
    // The rules need the allocation to cover the split, so they are one unit: written alone, one could meet the other
    // phone's change to its partner and leave a document the server refuses.
    if (ExpenseField.SPLIT in this || ExpenseField.CUSTOM_ALLOCATION in this) {
        add(ExpenseField.SPLIT)
        add(ExpenseField.CUSTOM_ALLOCATION)
    }
}
