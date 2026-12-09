package com.orbit.app.feature.expense

import com.orbit.app.core.MoneyLocale
import com.orbit.app.core.currencySignAfter
import com.orbit.app.core.currencySignBefore
import com.orbit.app.core.moneyInput
import com.orbit.app.core.parseMoney
import com.orbit.app.domain.model.DEFAULT_CURRENCY
import com.orbit.app.domain.model.Expense
import com.orbit.app.domain.model.ExpenseError
import com.orbit.app.domain.model.Member
import com.orbit.app.domain.model.ExpenseKind
import com.orbit.app.domain.model.Permissions
import com.orbit.app.domain.model.currencyDecimals
import com.orbit.app.domain.model.validateExpense
import com.orbit.app.domain.usecase.HUNDRED_PERCENT
import com.orbit.app.domain.usecase.allocateCustom
import com.orbit.app.domain.usecase.allocatePercentages
import com.orbit.app.domain.usecase.splitByWeights
import com.orbit.app.domain.usecase.splitEqually
import com.orbit.app.feature.item.ItemFace
import kotlinx.datetime.LocalDate

enum class ExpenseSplit { EQUAL, EXACT, PERCENTAGES, WEIGHTS }

/** A preview of the user's exact shares. These amounts are never persisted separately. */
data class ExpenseSplitProgress(val total: Long, val assigned: Long) {
    val remaining: Long? get() = (total - assigned).takeIf { it > 0 }
    val excess: Long? get() = (assigned - total).takeIf { it > 0 }
    val matched: Boolean get() = assigned == total
}

data class ExpenseUiState(
    val loading: Boolean = true,
    val loadFailed: Boolean = false,
    val missing: Boolean = false,
    val spaceName: String = "",
    /** The space's currency: every amount here is in its minor unit. */
    val currency: String = DEFAULT_CURRENCY,
    val title: String = "",
    val amount: String = "",
    val paidBy: String = "",
    val date: LocalDate? = null,
    val mode: ExpenseSplit = ExpenseSplit.EQUAL,
    val selected: Set<String> = emptySet(),
    val exact: Map<String, String> = emptyMap(),
    /** Typed percentages and weights. Neither is stored: they only become cents, as the custom amounts do. */
    val percentages: Map<String, String> = emptyMap(),
    val weights: Map<String, String> = emptyMap(),
    /** Who gets an even part of what the manual shares leave (#283). Kept while someone is left out. */
    val automatic: Set<String> = emptySet(),
    /** Opening an edit keeps its saved cents until the user changes the amount, the people or a share. */
    val allocationChanged: Boolean = false,
    val conversionFailed: Boolean = false,
    /** The members, and anyone who left but is still in the expense being edited. */
    val people: List<ItemFace> = emptyList(),
    val locale: MoneyLocale = MoneyLocale(".", ","),
    val original: Expense? = null,
    /** The stored shares being edited: the ledger entry's, or the planned cost's. */
    val saved: Map<String, Long>? = null,
    /** Planning an item's cost (#300): its title and the day it is done come from the item, and Save writes to it. */
    val planning: Boolean = false,
    /** A new item's planned cost, handed back to its screen as it closes (see `encodePlannedCost`). */
    val plannedCost: String? = null,
    val sourceItemId: String? = null,
    val sourceItemTitle: String? = null,
    val member: Member? = null,
    /** What the user may do in the space (ADR 0022). */
    val may: Permissions = Permissions().forRole(null),
    val submitting: Boolean = false,
    val failed: Boolean = false,
    val deleteOpen: Boolean = false,
    val pickingPayer: Boolean = false,
    val pickingSplit: Boolean = false,
    val pickingDate: Boolean = false,
    val closed: Boolean = false,
    /** The phone can read text from a photo (the platform's recogniser, #78). */
    val scanAvailable: Boolean = false,
    /** The sheet that offers the camera or the gallery is open. */
    val choosingReceipt: Boolean = false,
    /** A photo is being read. */
    val scanning: Boolean = false,
    val scanFailure: ReceiptScanFailure? = null,
    /** What the scanned receipt was read as (#98), for review. Never saved: it checks the amount, and #99 splits by it. */
    val receiptLines: List<ReceiptLine> = emptyList(),
    /** The line open in its sheet, being added or changed. */
    val lineDraft: ReceiptLineDraft? = null,
) {
    val editing: Boolean get() = original != null

    /** A checklist already supplies the title: the first thing to enter is the purchase amount. */
    val focusAmount: Boolean get() = !editing && !planning && sourceItemId != null
    val custom: Boolean get() = mode == ExpenseSplit.EXACT || mode == ExpenseSplit.PERCENTAGES
    val customAllocation: Map<String, Boolean>?
        get() = if (custom) selected.associateWith { it in automatic } else null
    private val automaticIds: Set<String> get() = if (custom) selected.intersect(automatic) else emptySet()

    private val manualValues: Map<String, Long>?
        get() = (selected - automaticIds).associateWith { typed(it) ?: return null }

    /** Approximate automatic percent labels never feed validation or allocation. */
    private val automaticPercentage: Long?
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

    /** The currency's sign, on the side of the amount the device writes it. */
    val currencyPrefix: String? get() = currencySignBefore(currency)
    val currencySuffix: String? get() = currencySignAfter(currency)
    private val decimals: Int get() = currencyDecimals(currency)
    val payer: ItemFace? get() = people.firstOrNull { it.id == paidBy }
    val cents: Long? get() = parseMoney(amount, locale, decimals)?.takeIf { it > 0 }

    /** What the empty amount shows: nothing yet, written the way the device writes money. */
    val amountPlaceholder: String get() = moneyInput(0, locale, decimals)

    /** Something is typed that is not an amount above zero. */
    val amountInvalid: Boolean get() = amount.isNotEmpty() && cents == null

    /** What each person's field shows in the current mode. A weight left alone is 1; an automatic share is empty. */
    val shareInputs: Map<String, String>
        get() = selected.associateWith { id ->
            when {
                mode == ExpenseSplit.EQUAL || id in automaticIds -> ""
                mode == ExpenseSplit.EXACT -> exact[id].orEmpty()
                mode == ExpenseSplit.PERCENTAGES -> percentages[id].orEmpty()
                else -> weights[id] ?: "1"
            }
        }

    /** What an automatic share comes to, shown greyed in its empty field. Missing while the split is not valid. */
    val automaticInputs: Map<String, String>
        get() = automaticIds.mapNotNull { id ->
            when (mode) {
                ExpenseSplit.EXACT -> split?.let { moneyInput(it[id] ?: 0L, locale, decimals) }
                else -> automaticPercentage?.takeIf { cents != null }?.let { moneyInput(it, locale) }
            }?.let { id to it }
        }.toMap()

    /** A typed field as a number: cents, hundredths of a percent or a whole weight. Null when it is not valid. */
    private fun typed(id: String): Long? {
        return when (mode) {
            ExpenseSplit.EQUAL -> null
            ExpenseSplit.EXACT -> parseMoney(exact[id].orEmpty(), locale, decimals)
            ExpenseSplit.PERCENTAGES -> parseMoney(percentages[id].orEmpty(), locale)?.takeIf { it <= HUNDRED_PERCENT }
            ExpenseSplit.WEIGHTS -> (weights[id] ?: "1").trim().toLongOrNull()?.takeIf { it >= 0 }
        }
    }

    val invalidShareIds: Set<String>
        get() = if (mode == ExpenseSplit.EQUAL) emptySet() else (selected - automaticIds).filter { typed(it) == null }
            .toSet()

    /** How much of the whole the typed fields cover: the total in cents, or 100 % in hundredths. */
    val splitProgress: ExpenseSplitProgress?
        get() {
            if (selected.isEmpty()) return null
            val whole = when (mode) {
                ExpenseSplit.EXACT -> cents ?: return null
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

    /** What the heading of the split says: how much of the total the shares cover, in any mode. */
    val splitTotals: ExpenseSplitProgress?
        get() = if (mode == ExpenseSplit.EXACT) {
            splitProgress
        } else {
            cents?.let { ExpenseSplitProgress(it, split?.values?.sum() ?: 0L) }
        }
    val split: Map<String, Long>?
        get() {
            val total = cents ?: return null
            if (selected.isEmpty() || selected.any { id -> people.none { it.id == id } }) return null
            if (mode == ExpenseSplit.EXACT && !allocationChanged && saved != null) return saved
            if (mode == ExpenseSplit.EQUAL) return splitEqually(total, selected)
            val values = manualValues ?: return null
            return when (mode) {
                ExpenseSplit.EQUAL, ExpenseSplit.EXACT -> allocateCustom(total, values, automaticIds)
                ExpenseSplit.PERCENTAGES -> allocatePercentages(total, values, automaticIds)
                ExpenseSplit.WEIGHTS -> splitByWeights(total, values)
            }
        }

    /** What each person's row shows: what was typed with custom amounts, else their part of the split, or nothing. */
    val shares: Map<String, Long>
        get() = selected.associateWith { id ->
            if (mode == ExpenseSplit.EXACT && id !in automaticIds) typed(id) ?: 0L else split?.get(id) ?: 0L
        }
    /**
     * Adding and editing expenses, and planning a cost, which is one to come, need the space's leave; a settlement is
     * its payer's to correct whatever it says (ADR 0022).
     */
    val canWrite: Boolean
        get() = may.expenses || original?.let { it.kind == ExpenseKind.SETTLEMENT && it.createdBy == member?.userId } == true

    val canSave: Boolean
        get() = canWrite && !loading && !loadFailed && !missing && !submitting && !scanning && !closed && member != null && date != null &&
                split?.let {
                    validateExpense(
                        title,
                        paidBy,
                        it,
                        cents ?: 0,
                        people.map { person -> person.id })
                        // A planned cost takes its title from the item, which may not have one yet.
                        .filterNot { planning && (it == ExpenseError.BlankTitle || it == ExpenseError.TitleTooLong) }
                        .isEmpty()
                } == true

    /** A new entry can start from a photo of its receipt: not an edit, and not a cost an item plans. */
    val canScan: Boolean
        get() = scanAvailable && canWrite && !editing && !planning && !scanning && !loading && !loadFailed &&
                !missing && !submitting && !closed

    /** What the receipt's lines add up to. */
    val receiptLinesTotal: Long get() = receiptLines.sumOf { it.amount }

    /**
     * How far the lines are from the amount: what they leave out (positive) or go over by (negative). Null when they
     * match or there is nothing to compare: it is a line to check, never a reason not to save.
     */
    val receiptDifference: Long?
        get() = cents?.takeIf { receiptLines.isNotEmpty() }?.let { it - receiptLinesTotal }?.takeIf { it != 0L }

    /** The amount typed in the line sheet, in minor units. */
    val lineDraftCents: Long? get() = lineDraft?.let { parseMoney(it.amount, locale, decimals) }?.takeIf { it > 0 }
    val canSaveLine: Boolean get() = lineDraft?.name?.isNotBlank() == true && lineDraftCents != null

    /** A planned cost is the item's, which every member edits; an entry is its creator's or a manager's to delete. */
    val canDelete: Boolean
        get() = member != null && (
                if (planning) {
                    saved != null
                } else {
                    original?.let { it.createdBy == member.userId || member.role.managesSpace } == true
                }
                ) &&
                !loading && !loadFailed && !missing && !submitting && !closed
}
