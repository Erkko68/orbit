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
import com.orbit.app.domain.usecase.ExpenseSplit
import com.orbit.app.domain.usecase.ExpenseSplitProgress
import com.orbit.app.domain.usecase.HUNDRED_PERCENT
import com.orbit.app.domain.usecase.SplitDraft
import com.orbit.app.domain.usecase.SplitLine
import com.orbit.app.feature.item.ItemFace
import kotlinx.datetime.LocalDate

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
    /** The list entries the saved receipt seems to have bought, offered to tick before the screen closes (#100). */
    val bought: BoughtOffer? = null,
) {
    val editing: Boolean get() = original != null

    /** A checklist already supplies the title: the first thing to enter is the purchase amount. */
    val focusAmount: Boolean get() = !editing && !planning && sourceItemId != null
    val custom: Boolean get() = mode == ExpenseSplit.EXACT || mode == ExpenseSplit.PERCENTAGES

    /** The split lists everyone with their share: not by line, where each line shows who had it. */
    val splitsByPerson: Boolean get() = mode != ExpenseSplit.LINES

    /** Each person types their share: not when it is even or comes from the lines. */
    val sharesTyped: Boolean get() = mode != ExpenseSplit.EQUAL && mode != ExpenseSplit.LINES
    val customAllocation: Map<String, Boolean>?
        get() = if (custom) selected.associateWith { it in automatic } else null
    private val draft: SplitDraft
        get() = SplitDraft(
            total = cents,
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
            lines = receiptLines.map { SplitLine(it.amount, lineMembers(it.members)) },
        )

    /** Who has a line: its own people, or everyone in the split. */
    fun lineMembers(members: Set<String>?): Set<String> = members ?: selected
    private val automaticIds: Set<String> get() = draft.automaticIds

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
                !sharesTyped || id in automaticIds -> ""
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
                else -> draft.automaticPercentage?.takeIf { cents != null }?.let { moneyInput(it, locale) }
            }?.let { id to it }
        }.toMap()

    val invalidShareIds: Set<String> get() = draft.invalidIds

    /** How much of the whole the typed fields cover: the total in cents, or 100 % in hundredths. */
    val splitProgress: ExpenseSplitProgress? get() = draft.progress

    /** What the heading of the split says: how much of the total the shares cover, in any mode. */
    val splitTotals: ExpenseSplitProgress?
        get() = if (mode == ExpenseSplit.EXACT) {
            splitProgress
        } else {
            cents?.let { ExpenseSplitProgress(it, split?.values?.sum() ?: 0L) }
        }
    val split: Map<String, Long>?
        get() {
            if (selected.isEmpty() || selected.any { id -> people.none { it.id == id } }) return null
            if (cents != null && mode == ExpenseSplit.EXACT && !allocationChanged && saved != null) return saved
            return draft.split
        }

    /** What each person's row shows: what was typed with custom amounts, else their part of the split, or nothing. */
    val shares: Map<String, Long> get() = draft.shares(split)

    /**
     * Adding and editing expenses, and planning a cost, which is one to come, need the space's leave; a settlement is
     * its payer's to correct whatever it says (ADR 0022).
     */
    val canWrite: Boolean
        get() = may.expenses || original?.let { it.kind == ExpenseKind.SETTLEMENT && it.createdBy == member?.userId } == true

    /** What is typed here can change: the user may write the expense and it is not being saved. */
    val editable: Boolean get() = canWrite && !submitting

    /** The form is on screen and nothing is being written: it is neither loading, failed, missing nor done. */
    val idle: Boolean get() = !loading && !loadFailed && !missing && !submitting && !closed

    val canSave: Boolean
        get() = canWrite && idle && !scanning && bought == null && member != null && date != null &&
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
        get() = scanAvailable && canWrite && idle && !editing && !planning && !scanning

    /** The receipt's lines: they are typed in, so only for who can write, and not for a settlement, which is one payment. */
    val showsLines: Boolean get() = canWrite && original?.kind != ExpenseKind.SETTLEMENT

    /** The faces of who has [line], shown on it while the split goes by line. */
    fun linePeople(line: ReceiptLine): List<ItemFace> =
        if (mode == ExpenseSplit.LINES) people.filter { it.id in lineMembers(line.members) } else emptyList()

    /** What the receipt's lines add up to. */
    val receiptLinesTotal: Long get() = receiptLines.sumOf { it.amount }

    /**
     * How far the lines are from the amount: what they leave out (positive) or go over by (negative). Null when they
     * match or there is nothing to compare. A line to check, which stops Save only by line, where it is the split.
     */
    val receiptDifference: Long?
        get() = cents?.takeIf { receiptLines.isNotEmpty() || !splitsByPerson }?.let { it - receiptLinesTotal }
            ?.takeIf { it != 0L }

    /** The amount typed in the line sheet, in minor units. */
    val lineDraftCents: Long? get() = lineDraft?.let { parseMoney(it.amount, locale, decimals) }?.takeIf { it > 0 }
    val canSaveLine: Boolean
        get() = lineDraft?.let { it.name.isNotBlank() && it.quantity > 0 && it.members?.isEmpty() != true } == true &&
                lineDraftCents != null

    /** A planned cost is the item's, which every member edits; an entry is its creator's or a manager's to delete. */
    val canDelete: Boolean
        get() = member != null && (
                if (planning) {
                    saved != null
                } else {
                    original?.let { it.createdBy == member.userId || member.role.managesSpace } == true
                }
                ) && idle
}
