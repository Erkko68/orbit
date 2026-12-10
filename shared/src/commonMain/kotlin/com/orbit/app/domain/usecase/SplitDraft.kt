package com.orbit.app.domain.usecase

/** How an expense is split: evenly, by custom amounts, by percentages, by weights (#54, #55) or by receipt line (#99). */
enum class ExpenseSplit { EQUAL, EXACT, PERCENTAGES, WEIGHTS, LINES }

/** A preview of the user's exact shares. These amounts are never persisted separately. */
data class ExpenseSplitProgress(val total: Long, val assigned: Long) {
    val remaining: Long? get() = (total - assigned).takeIf { it > 0 }
    val excess: Long? get() = (assigned - total).takeIf { it > 0 }
    val matched: Boolean get() = assigned == total
}

/**
 * What a split is made of, in numbers: the total, the [mode], who is [selected], who is [automatic] (#283) and each
 * manual person's typed [values] already parsed (cents, hundredths of a percent or a whole weight; null when not
 * valid). By [lines], each receipt line is shared by its own people. Parsing and formatting stay with the caller; this
 * works out the cents.
 */
data class SplitDraft(
    val total: Long?,
    val mode: ExpenseSplit,
    val selected: Set<String>,
    val automatic: Set<String> = emptySet(),
    val values: Map<String, Long?> = emptyMap(),
    val lines: List<SplitLine> = emptyList(),
) {
    private val custom: Boolean get() = mode == ExpenseSplit.EXACT || mode == ExpenseSplit.PERCENTAGES

    /** Each person types their share: not when it is even or comes from the lines. */
    private val typedMode: Boolean get() = mode != ExpenseSplit.EQUAL && mode != ExpenseSplit.LINES

    /** Who gets an even part of what the manual shares leave. Only the custom modes have them. */
    val automaticIds: Set<String> get() = if (custom) selected.intersect(automatic) else emptySet()

    private fun typed(id: String): Long? = if (typedMode) values[id] else null

    private val manualValues: Map<String, Long>?
        get() = (selected - automaticIds).associateWith { typed(it) ?: return null }

    /** Who typed something that is not a valid number. */
    val invalidIds: Set<String>
        get() = if (!typedMode) emptySet() else (selected - automaticIds).filter { typed(it) == null }
            .toSet()

    /** Approximate automatic percent labels never feed validation or allocation. */
    val automaticPercentage: Long?
        get() {
            val values = manualValues ?: return null
            var remaining = HUNDRED_PERCENT
            for (value in values.values) {
                if (value > remaining) return null
                remaining -= value
            }
            val count = automaticIds.size.takeIf { it > 0 } ?: return null
            return remaining / count
        }

    /** How much of the whole the typed fields or the lines cover: the total in cents, or 100 % in hundredths. */
    val progress: ExpenseSplitProgress?
        get() {
            if (mode == ExpenseSplit.LINES) return total?.let { ExpenseSplitProgress(it, lines.sumOf { line -> line.amount }) }
            if (selected.isEmpty()) return null
            val whole = when (mode) {
                ExpenseSplit.EXACT -> total ?: return null
                ExpenseSplit.PERCENTAGES -> HUNDRED_PERCENT
                else -> return null
            }
            var assigned = 0L
            for (id in selected - automaticIds) {
                val share = typed(id) ?: return null
                if (share > Long.MAX_VALUE - assigned) return null
                assigned += share
            }
            return ExpenseSplitProgress(whole, if (automaticIds.isNotEmpty() && assigned <= whole) whole else assigned)
        }

    /** The cents of each person, or null while the total, the people or a typed value is not valid. */
    val split: Map<String, Long>?
        get() {
            val total = total ?: return null
            if (selected.isEmpty()) return null
            if (mode == ExpenseSplit.EQUAL) return splitEqually(total, selected)
            if (mode == ExpenseSplit.LINES) return splitByLines(total, lines)
            val values = manualValues ?: return null
            return when (mode) {
                ExpenseSplit.EQUAL, ExpenseSplit.EXACT -> allocateCustom(total, values, automaticIds)
                ExpenseSplit.PERCENTAGES -> allocatePercentages(total, values, automaticIds)
                ExpenseSplit.WEIGHTS -> splitByWeights(total, values)
                ExpenseSplit.LINES -> null
            }
        }

    /** What each person's row shows: what was typed with custom amounts, else their part of [of], or nothing. */
    fun shares(of: Map<String, Long>? = split): Map<String, Long> = selected.associateWith { id ->
        if (mode == ExpenseSplit.EXACT && id !in automaticIds) typed(id) ?: 0L else of?.get(id) ?: 0L
    }
}
