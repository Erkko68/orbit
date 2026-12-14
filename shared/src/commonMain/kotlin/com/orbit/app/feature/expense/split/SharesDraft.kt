package com.orbit.app.feature.expense.split

import com.orbit.app.core.MoneyLocale
import com.orbit.app.core.isMoneyInput
import com.orbit.app.core.moneyInput
import com.orbit.app.core.parseMoney
import com.orbit.app.domain.usecase.ExpenseSplit
import com.orbit.app.domain.usecase.HUNDRED_PERCENT
import com.orbit.app.domain.usecase.SplitDraft
import com.orbit.app.domain.usecase.SplitLine
import com.orbit.app.domain.usecase.splitByWeights

/**
 * Who an expense is split between and what was typed for each of them, as typed. It knows neither the amount nor the
 * currency: [numbers] puts them together in the domain's [SplitDraft], which works out the cents.
 */
data class SharesDraft(
    val mode: ExpenseSplit = ExpenseSplit.EQUAL,
    val selected: Set<String> = emptySet(),
    val exact: Map<String, String> = emptyMap(),
    /** Typed percentages and weights. Neither is stored: they only become cents, as the custom amounts do. */
    val percentages: Map<String, String> = emptyMap(),
    val weights: Map<String, String> = emptyMap(),
    /** Who gets an even part of what the manual shares leave (#283). Kept while someone is left out. */
    val automatic: Set<String> = emptySet(),
    /** Opening an edit keeps its saved cents until the user changes the amount, the people or a share. */
    val changed: Boolean = false,
    /** The last mode picked could not start from the split, which was not valid yet. */
    val conversionFailed: Boolean = false,
    /** The sheet that picks the mode is open. */
    val picking: Boolean = false,
) {
    val custom: Boolean get() = mode == ExpenseSplit.EXACT || mode == ExpenseSplit.PERCENTAGES

    /** The split lists everyone with their share: not by line, where each line shows who had it. */
    val byPerson: Boolean get() = mode != ExpenseSplit.LINES

    /** Each person types their share: not when it is even or comes from the lines. */
    val typed: Boolean get() = mode != ExpenseSplit.EQUAL && mode != ExpenseSplit.LINES

    /** Who is automatic among the people of a custom split, as it is stored. */
    val customAllocation: Map<String, Boolean>?
        get() = if (custom) selected.associateWith { it in automatic } else null

    /** What each person's field shows in the current mode. A weight left alone is 1; an automatic share is empty. */
    val inputs: Map<String, String>
        get() = selected.associateWith { id ->
            when {
                !typed || custom && id in automatic -> ""
                mode == ExpenseSplit.EXACT -> exact[id].orEmpty()
                mode == ExpenseSplit.PERCENTAGES -> percentages[id].orEmpty()
                else -> weights[id] ?: "1"
            }
        }

    /** The split in numbers: [total] and the receipt's [lines], with what was typed read as the device writes money. */
    fun numbers(total: Long?, lines: List<SplitLine>, locale: MoneyLocale, decimals: Int) = SplitDraft(
        total = total,
        mode = mode,
        selected = selected,
        automatic = automatic,
        values = selected.associateWith { id ->
            when (mode) {
                ExpenseSplit.EQUAL, ExpenseSplit.LINES -> null
                ExpenseSplit.EXACT -> parseMoney(exact[id].orEmpty(), locale, decimals)
                ExpenseSplit.PERCENTAGES ->
                    parseMoney(percentages[id].orEmpty(), locale)?.takeIf { it <= HUNDRED_PERCENT }
                ExpenseSplit.WEIGHTS -> (weights[id] ?: "1").trim().toLongOrNull()?.takeIf { it >= 0 }
            }
        },
        lines = lines,
    )

    fun openPicker(): SharesDraft = copy(picking = true)

    fun closePicker(): SharesDraft = copy(picking = false)

    /**
     * Custom amounts and percentages start from the [split] on screen (#55's simple conversion, so a round trip may
     * move a cent), or all automatic coming from Equal. Who is automatic stays between the two; from Weights nobody
     * is. Drafts of people left out are dropped. Without a valid [split] there is nothing to convert: the mode stays,
     * with why.
     */
    fun withMode(mode: ExpenseSplit, split: Map<String, Long>?, locale: MoneyLocale, decimals: Int): SharesDraft {
        if (mode == this.mode) return closePicker()
        val next = copy(
            mode = mode,
            exact = emptyMap(),
            percentages = emptyMap(),
            automatic = emptySet(),
            changed = true,
            picking = false,
        )
        if (!next.custom) return next
        if (this.mode == ExpenseSplit.EQUAL) return next.copy(automatic = selected)
        val percentages = mode == ExpenseSplit.PERCENTAGES
        val values = (if (percentages) split?.let { splitByWeights(HUNDRED_PERCENT, it) } else split)
            ?: return copy(conversionFailed = true, picking = false)
        val inputs = selected.associateWith { moneyInput(values[it] ?: 0L, locale, if (percentages) 2 else decimals) }
        val kept = next.copy(automatic = if (custom) automatic else emptySet())
        return if (percentages) kept.copy(percentages = inputs) else kept.copy(exact = inputs)
    }

    /** Leaves someone out, or back in: they keep their draft and status, and someone new to a custom split is automatic. */
    fun withToggled(id: String): SharesDraft {
        if (id in selected) return copy(selected = selected - id, changed = true)
        val known = id in exact || id in percentages || id in automatic
        return copy(
            selected = selected + id,
            automatic = if (custom && !known) automatic + id else automatic,
            changed = true,
        )
    }

    /** Types a share, which is then manual. It takes only what it can hold: a letter or a sign never gets in. */
    fun withShare(id: String, value: String): SharesDraft {
        val allowed = if (mode == ExpenseSplit.WEIGHTS) value.all { it in '0'..'9' } else isMoneyInput(value)
        if (!allowed || id !in selected || value == inputs[id]) return this
        val manual = copy(automatic = automatic - id, changed = true)
        return when (mode) {
            ExpenseSplit.EQUAL, ExpenseSplit.LINES -> this
            ExpenseSplit.EXACT -> manual.copy(exact = exact + (id to value))
            ExpenseSplit.PERCENTAGES -> manual.copy(percentages = percentages + (id to value))
            ExpenseSplit.WEIGHTS -> manual.copy(weights = weights + (id to value))
        }
    }

    fun withAutomatic(id: String): SharesDraft =
        if (custom && id in selected) copy(automatic = automatic + id, changed = true) else this

    companion object {
        /**
         * The [saved] shares and who was automatic in their [allocation], or an even split between [everyone] with
         * nothing saved. Stored shares are authoritative: opening an edit never splits or rounds them again.
         */
        fun of(
            saved: Map<String, Long>?,
            allocation: Map<String, Boolean>?,
            everyone: Set<String>,
            locale: MoneyLocale,
            decimals: Int,
        ): SharesDraft {
            val people = allocation?.keys ?: saved?.keys
            return SharesDraft(
                mode = if (saved == null) ExpenseSplit.EQUAL else ExpenseSplit.EXACT,
                selected = people ?: everyone,
                exact = people.orEmpty().associateWith { moneyInput(saved?.get(it) ?: 0L, locale, decimals) },
                automatic = allocation.orEmpty().filterValues { it }.keys,
            )
        }
    }
}
