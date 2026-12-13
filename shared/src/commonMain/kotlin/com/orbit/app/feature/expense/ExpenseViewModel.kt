package com.orbit.app.feature.expense

import com.orbit.app.domain.usecase.ExpenseSplit
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.orbit.app.core.Load
import com.orbit.app.core.asLoad
import com.orbit.app.core.attempt
import com.orbit.app.core.deviceMoneyLocale
import com.orbit.app.core.isMoneyInput
import com.orbit.app.core.moneyInput
import com.orbit.app.core.navigation.decodePlannedCost
import com.orbit.app.core.navigation.encodePlannedCost
import com.orbit.app.core.orOnFailure
import com.orbit.app.core.receipt.ReceiptImage
import com.orbit.app.core.receipt.ReceiptPick
import com.orbit.app.core.receipt.ReceiptTextRecognizer
import com.orbit.app.core.valueOrNull
import com.orbit.app.domain.model.Cost
import com.orbit.app.domain.model.DEFAULT_CURRENCY
import com.orbit.app.domain.model.Expense
import com.orbit.app.domain.model.Item
import com.orbit.app.domain.model.Permissions
import com.orbit.app.domain.model.ModuleType
import com.orbit.app.domain.model.NewExpense
import com.orbit.app.domain.model.currencyDecimals
import com.orbit.app.domain.model.doableBy
import com.orbit.app.domain.repository.AuthRepository
import com.orbit.app.domain.repository.ExpenseRepository
import com.orbit.app.domain.repository.ItemRepository
import com.orbit.app.domain.repository.SpaceRepository
import com.orbit.app.domain.usecase.HUNDRED_PERCENT
import com.orbit.app.domain.usecase.matchBoughtEntries
import com.orbit.app.domain.usecase.readReceipt
import com.orbit.app.domain.usecase.splitByWeights
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import com.orbit.app.feature.item.ItemFace
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import kotlin.math.absoluteValue
import kotlin.time.Clock

/**
 * One explicit Save writes a new entry or edits the existing one. Nothing is persisted while typing. With an [itemId]
 * the same form plans that item's cost instead (#300): Save writes it to the item, and completing the item adds it to
 * the ledger (ADR 0014). With a [draftCost] it plans the cost of an item not created yet: Save hands it back to the
 * item screen as [ExpenseUiState.plannedCost], and Create writes it. With [scanOnOpen] a new entry starts by reading its
 * receipt, as soon as the form can take one.
 */
class ExpenseViewModel(
    private val spaceId: String,
    private val expenseId: String,
    private val itemId: String,
    draftCost: String,
    private val expenses: ExpenseRepository,
    spaces: SpaceRepository,
    auth: AuthRepository,
    private val items: ItemRepository,
    private val receipts: ReceiptTextRecognizer,
    private val sourceItemId: String = "",
    scanOnOpen: Boolean = false,
) : ViewModel() {
    private val drafting = draftCost.isNotEmpty()
    private val draft = if (drafting) decodePlannedCost(draftCost) else null
    private val planning = itemId.isNotEmpty() || drafting
    private val retries = Channel<Unit>(Channel.CONFLATED)
    private val form = MutableStateFlow<ExpenseUiState?>(null)
    private val locale = deviceMoneyLocale()
    private val scanAvailable = receipts.isAvailable()
    private val today = Clock.System.todayIn(TimeZone.currentSystemDefault())
    private val loaded = combine(
        spaces.observeSpaces(),
        spaces.observeMembers(spaceId),
        if (expenseId.isEmpty()) flowOf(emptyList<Expense>()) else expenses.observeExpenses(spaceId),
        auth.session,
        when {
            // The item whose cost this is, or whose checklist it buys: what the screen is about.
            itemId.isNotEmpty() || sourceItemId.isNotEmpty() -> items.observeItems(spaceId)
            // Only names the item an expense came from.
            expenseId.isNotEmpty() -> items.observeItems(spaceId).onStart { emit(emptyList()) }
                .orOnFailure("Loading the item of expense $expenseId", emptyList())

            else -> flowOf(emptyList<Item>())
        },
    ) { allSpaces, members, ledger, user, spaceItems ->
        val space = allSpaces.firstOrNull { it.id == spaceId }
        val original = ledger.firstOrNull { it.id == expenseId }
        val item = spaceItems.firstOrNull { it.id == (itemId.ifEmpty { sourceItemId }) }
        val cost = if (drafting) draft else if (planning) item?.modules?.cost else null
        // What is edited: the ledger entry, or the cost the item plans in the same shape.
        val saved = original?.split ?: cost?.split
        val savedPayer = original?.paidBy ?: cost?.paidBy
        val member = members.firstOrNull { it.userId == user?.id }
        val currentIds = members.map { it.userId }.toSet()
        val knownIds = currentIds + space?.formerMembers.orEmpty().keys + saved.orEmpty().keys
        val allocation = (original?.customAllocation ?: cost?.customAllocation)
            ?.takeIf { it.keys.all { id -> id in knownIds } }
        val formerIds = (saved.orEmpty().keys + listOfNotNull(savedPayer) + allocation.orEmpty().keys) - currentIds
        val people = members.mapIndexed { index, it -> ItemFace(it.userId, it.displayName, index, it.photoUrl) } +
                formerIds.sorted().mapIndexed { index, it ->
                    ItemFace(it, space?.formerMembers?.get(it) ?: it, members.size + index, null)
                }
        val currency = space?.currency ?: DEFAULT_CURRENCY
        val decimals = currencyDecimals(currency)
        ExpenseUiState(
            loading = false,
            missing = space == null || member == null || (expenseId.isNotEmpty() && original == null) ||
                    (itemId.isNotEmpty() && item == null) ||
                    (sourceItemId.isNotEmpty() && item?.modules?.checklist == null),
            spaceName = space?.name.orEmpty(),
            currency = currency,
            title = original?.title ?: item?.title.orEmpty(),
            amount = saved?.let { moneyInput(it.values.sum(), locale, decimals) }.orEmpty(),
            paidBy = savedPayer ?: user?.id.orEmpty(),
            date = original?.date ?: today,
            // Stored shares are authoritative: opening an edit never splits or rounds them again.
            mode = if (saved == null) ExpenseSplit.EQUAL else ExpenseSplit.EXACT,
            selected = allocation?.keys ?: saved?.keys ?: currentIds,
            exact = (allocation?.keys ?: saved?.keys).orEmpty().associateWith {
                moneyInput(saved?.get(it) ?: 0L, locale, decimals)
            },
            automatic = allocation.orEmpty().filterValues { it }.keys,
            people = people,
            locale = locale,
            original = original,
            saved = saved,
            planning = planning,
            sourceItemId = original?.itemId ?: sourceItemId.takeIf { it.isNotEmpty() },
            sourceItemTitle = spaceItems.firstOrNull { it.id == (original?.itemId ?: sourceItemId) }?.title,
            member = member,
            may = (space?.permissions ?: Permissions()).forRole(member?.role),
        )
    }.asLoad("Loading expense $expenseId in $spaceId", retries)

    val uiState = combine(loaded, form) { load, edits ->
        val context = load.valueOrNull
        val state = edits ?: context ?: ExpenseUiState(locale = locale)
        state.copy(
            loading = load == Load.Loading,
            loadFailed = load == Load.Failed,
            missing = context?.missing ?: false,
            spaceName = context?.spaceName ?: state.spaceName,
            currency = context?.currency ?: state.currency,
            people = context?.people ?: state.people,
            original = context?.original ?: state.original,
            saved = context?.saved ?: state.saved,
            planning = planning,
            sourceItemId = context?.sourceItemId ?: state.sourceItemId,
            sourceItemTitle = context?.sourceItemTitle,
            member = context?.member,
            may = context?.may ?: state.may,
            scanAvailable = scanAvailable,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ExpenseUiState())

    init {
        // Opened from the receipt button: the camera or the gallery as soon as the form can take a scan.
        if (scanOnOpen) {
            viewModelScope.launch {
                uiState.first { it.canScan }
                scanReceipt()
            }
        }
    }

    private fun edit(change: (ExpenseUiState) -> ExpenseUiState) {
        val current = uiState.value
        if (!current.submitting && !current.loading && !current.loadFailed && !current.closed && current.bought == null) {
            form.value = change(current.copy(conversionFailed = false, scanFailure = null)).copy(failed = false)
        }
    }

    fun onTitleChange(value: String) = edit { it.copy(title = value) }

    /** Amounts, percentages and weights take only what they can hold: a letter or a sign never reaches the state. */
    fun onAmountChange(value: String) = edit {
        if (isMoneyInput(value) && value != it.amount) it.copy(amount = value, allocationChanged = true) else it
    }

    fun openPayerPicker() = edit { it.copy(pickingPayer = true) }
    fun dismissPayerPicker() = edit { it.copy(pickingPayer = false) }
    fun selectPayer(id: String) = edit { it.copy(paidBy = id, pickingPayer = false) }
    fun openSplitPicker() = edit { it.copy(pickingSplit = true) }
    fun dismissSplitPicker() = edit { it.copy(pickingSplit = false) }
    fun openDatePicker() = edit { it.copy(pickingDate = true) }
    fun dismissDatePicker() = edit { it.copy(pickingDate = false) }

    fun pickDate(day: LocalDate) = edit { it.copy(date = day, pickingDate = false) }

    fun scanReceipt() = edit { if (it.canScan) it.copy(choosingReceipt = true, scanFailure = null) else it }
    fun dismissScan() = edit { it.copy(choosingReceipt = false) }

    /**
     * The camera or the gallery answered. A photo is read on the phone (ADR 0024), and what is found only fills in the
     * form: the total always replaces the amount, the lines replace the last scan's for review, the merchant becomes
     * the title only while there is none, and nothing is saved until Save. Whatever goes wrong is said, and the form
     * stays as it was to fill in by hand.
     */
    fun onReceiptPick(pick: ReceiptPick) {
        when (pick) {
            ReceiptPick.Cancelled -> edit { it.copy(choosingReceipt = false) }
            ReceiptPick.NoCamera ->
                edit { it.copy(choosingReceipt = false, scanFailure = ReceiptScanFailure.NO_CAMERA) }

            ReceiptPick.Failed -> edit { it.copy(choosingReceipt = false, scanFailure = ReceiptScanFailure.FAILED) }

            is ReceiptPick.Picked -> recognise(pick.image)
        }
    }

    private fun recognise(image: ReceiptImage) {
        if (!uiState.value.canScan) return
        edit { it.copy(choosingReceipt = false, scanning = true, scanFailure = null) }
        viewModelScope.launch {
            val lines = attempt("Reading a receipt for $spaceId") { receipts.recognise(image) }
            // What was typed while it read stays; the scan only replaces the amount and the lines, and fills in an
            // empty title.
            form.value = requireNotNull(form.value).let { current ->
                val decimals = currencyDecimals(current.currency)
                val reading = lines.getOrNull()?.let { readReceipt(it, decimals) }
                current.copy(
                    scanning = false,
                    scanFailure = when {
                        reading == null -> ReceiptScanFailure.FAILED
                        lines.getOrThrow().isEmpty() -> ReceiptScanFailure.NO_TEXT
                        reading.total == null -> ReceiptScanFailure.NO_TOTAL
                        else -> null
                    },
                    title = reading?.merchant?.takeIf { current.title.isBlank() } ?: current.title,
                    amount = reading?.total?.let { moneyInput(it, current.locale, decimals) } ?: current.amount,
                    allocationChanged = current.allocationChanged || reading?.total != null,
                    receiptLines = reading?.items?.mapIndexed { index, item ->
                        ReceiptLine(index + 1, item.name, item.quantity, item.amount)
                    } ?: current.receiptLines,
                    lineDraft = null,
                )
            }
        }
    }

    /** A line of the receipt opens in its sheet, to change or remove it. A discount shows what it takes off. */
    fun openReceiptLine(id: Int) = edit { state ->
        val line = state.receiptLines.firstOrNull { it.id == id } ?: return@edit state
        val amount = moneyInput(line.amount.absoluteValue, state.locale, currencyDecimals(state.currency))
        state.copy(lineDraft = ReceiptLineDraft(id, line.name, amount, line.quantity, line.members))
    }

    /** A line the scan missed, added by hand. */
    fun addReceiptLine() = edit { it.copy(lineDraft = ReceiptLineDraft()) }
    fun onLineNameChange(value: String) = edit { it.copy(lineDraft = it.lineDraft?.copy(name = value)) }
    fun onLineAmountChange(value: String) = edit {
        if (isMoneyInput(value)) it.copy(lineDraft = it.lineDraft?.copy(amount = value)) else it
    }

    fun onLineQuantityChange(value: Int) = edit { it.copy(lineDraft = it.lineDraft?.copy(quantity = value)) }

    /** Who had the line: starting from everyone, and back to everyone once all of the split have it again. */
    fun toggleLineMember(id: String) = edit { state ->
        val draft = state.lineDraft ?: return@edit state
        val members = state.lineMembers(draft.members).let { if (id in it) it - id else it + id }
        state.copy(lineDraft = draft.copy(members = members.takeUnless { it == state.selected }))
    }

    fun dismissReceiptLine() = edit { it.copy(lineDraft = null) }

    /** The sheet's line replaces the one it opened, keeping whether it is a discount, or joins the end. */
    fun saveReceiptLine() = edit { state ->
        val draft = state.lineDraft
        val amount = state.lineDraftCents
        if (draft == null || amount == null || !state.canSaveLine) return@edit state
        val name = draft.name.trim()
        val lines = if (draft.id == null) {
            val id = (state.receiptLines.maxOfOrNull { it.id } ?: 0) + 1
            state.receiptLines + ReceiptLine(id, name, draft.quantity, amount, draft.members)
        } else {
            state.receiptLines.map {
                if (it.id != draft.id) return@map it
                it.copy(
                    name = name,
                    quantity = draft.quantity,
                    amount = if (it.amount < 0) -amount else amount,
                    members = draft.members,
                )
            }
        }
        state.copy(receiptLines = lines, lineDraft = null)
    }

    fun removeReceiptLine() = edit { state ->
        state.copy(receiptLines = state.receiptLines.filterNot { it.id == state.lineDraft?.id }, lineDraft = null)
    }

    /**
     * Custom amounts and percentages start from the split on screen (#55's simple conversion, so a round trip may move
     * a cent), or all automatic coming from Equal. Who is automatic stays between the two; from Weights nobody is.
     * Drafts of people left out are dropped. A split that is not valid yet cannot be converted: it stays, with why.
     */
    fun selectSplit(mode: ExpenseSplit) = edit { state ->
        if (mode == state.mode) return@edit state.copy(pickingSplit = false)
        val next = state.copy(
            mode = mode,
            exact = emptyMap(),
            percentages = emptyMap(),
            automatic = emptySet(),
            allocationChanged = true,
            pickingSplit = false,
        )
        if (!next.custom) return@edit next
        if (state.mode == ExpenseSplit.EQUAL) return@edit next.copy(automatic = state.selected)
        val split = state.split
        val values =
            (if (mode == ExpenseSplit.PERCENTAGES) split?.let { splitByWeights(HUNDRED_PERCENT, it) } else split)
                ?: return@edit state.copy(conversionFailed = true, pickingSplit = false)
        val decimals = if (mode == ExpenseSplit.PERCENTAGES) 2 else currencyDecimals(state.currency)
        val inputs = state.selected.associateWith { moneyInput(values[it] ?: 0L, state.locale, decimals) }
        val automatic = if (state.custom) state.automatic else emptySet()
        if (mode == ExpenseSplit.EXACT) next.copy(exact = inputs, automatic = automatic)
        else next.copy(percentages = inputs, automatic = automatic)
    }

    /** Someone added back keeps their draft and status; someone new to a custom split starts automatic. */
    fun toggleMember(id: String) = edit {
        if (it.people.none { person -> person.id == id }) return@edit it
        if (id in it.selected) return@edit it.copy(selected = it.selected - id, allocationChanged = true)
        val known = id in it.exact || id in it.percentages || id in it.automatic
        it.copy(
            selected = it.selected + id,
            automatic = if (it.custom && !known) it.automatic + id else it.automatic,
            allocationChanged = true,
        )
    }

    fun onShareChange(id: String, value: String) = edit {
        val allowed = if (it.mode == ExpenseSplit.WEIGHTS) value.all { c -> c in '0'..'9' } else isMoneyInput(value)
        if (!allowed || id !in it.selected || value == it.shareInputs[id]) return@edit it
        val state = it.copy(automatic = it.automatic - id, allocationChanged = true)
        when (it.mode) {
            ExpenseSplit.EQUAL, ExpenseSplit.LINES -> it
            ExpenseSplit.EXACT -> state.copy(exact = it.exact + (id to value))
            ExpenseSplit.PERCENTAGES -> state.copy(percentages = it.percentages + (id to value))
            ExpenseSplit.WEIGHTS -> state.copy(weights = it.weights + (id to value))
        }
    }

    fun makeAutomatic(id: String) = edit {
        if (it.custom && id in it.selected) it.copy(automatic = it.automatic + id, allocationChanged = true) else it
    }

    fun requestDelete() {
        if (uiState.value.canDelete) edit { it.copy(deleteOpen = true) }
    }

    fun dismissDelete() = edit { it.copy(deleteOpen = false) }
    fun retry() {
        if (uiState.value.loadFailed) retries.trySend(Unit)
    }

    fun save() {
        val state = uiState.value
        if (!state.canSave || form.value?.submitting == true) return
        val split = state.split ?: return
        val offer: suspend () -> BoughtOffer? =
            if (expenseId.isEmpty() && !planning) ({ boughtBy(state) }) else ({ null })
        submit(state, "Saving expense in $spaceId", offer) {
            val date = requireNotNull(state.date)
            val cost = Cost(state.paidBy, split, state.customAllocation)
            when {
                drafting -> hand(cost)
                planning -> items.setModule(spaceId, itemId, cost)
                expenseId.isEmpty() -> expenses.add(
                    spaceId, NewExpense(
                        state.title.trim(), state.paidBy, split, date,
                        itemId = state.sourceItemId,
                        customAllocation = state.customAllocation
                    )
                )

                else -> expenses.edit(
                    spaceId, expenseId, state.title.trim(), state.paidBy, split, date, state.customAllocation,
                )
            }
        }
    }

    fun delete() {
        val state = uiState.value
        if (!state.canDelete || !state.deleteOpen || form.value?.submitting == true) return
        submit(state, "Deleting expense $expenseId") {
            when {
                drafting -> hand(null)
                planning -> items.removeModule(spaceId, itemId, ModuleType.COST)
                else -> expenses.delete(spaceId, expenseId)
            }
        }
    }

    /** A new item's cost goes back to its screen, written by nothing here. */
    private fun hand(cost: Cost?) {
        form.value = form.value?.copy(plannedCost = encodePlannedCost(cost))
    }

    /**
     * What the saved receipt seems to have bought (#100): the open entries of the lists this member can tick whose words
     * are on one of its lines, or null when there are none. A discount is not something bought.
     */
    private suspend fun boughtBy(state: ExpenseUiState): BoughtOffer? {
        val names = state.receiptLines.filter { it.amount > 0 }.map { it.name }
        if (names.isEmpty()) return null
        val open = items.observeItems(spaceId).first().filter { it.doableBy(state.member?.userId, state.may) }
        val entries = matchBoughtEntries(names, open).takeIf { it.isNotEmpty() } ?: return null
        val finishable = open.filter { item -> item.modules.cost == null && entries.any { it.itemId == item.id } }
            .associate { item ->
                item.id to item.modules.checklist?.entries.orEmpty().filter { !it.checked }.map { it.id }.toSet()
            }
        return BoughtOffer(entries, open = finishable)
    }

    fun toggleBought(key: String) {
        val offer = form.value?.bought?.takeIf { !it.applying } ?: return
        val ticked = if (key in offer.ticked) offer.ticked - key else offer.ticked + key
        form.value = form.value?.copy(bought = offer.copy(ticked = ticked, failed = false))
    }

    /**
     * Ticks what is still ticked in the sheet, as bought, and completes a list once everything it had open is ticked
     * (ADR 0008). Whatever fails stays in the sheet, to try again or leave.
     */
    fun confirmBought() {
        val offer = form.value?.bought?.takeIf { !it.applying } ?: return
        form.value = form.value?.copy(bought = offer.copy(applying = true, failed = false))
        viewModelScope.launch {
            val ticking = offer.entries.filter { it.key in offer.ticked }
            val failed = ticking.filter { entry ->
                attempt("Ticking entry ${entry.entryId} of ${entry.itemId} in $spaceId") {
                    items.setEntryChecked(spaceId, entry.itemId, entry.entryId, true)
                }.isFailure
            }.map { it.key }.toMutableSet()
            // What each list still has open once what was ticked is done.
            fun openAfter(): Map<String, Set<String>> = offer.open.mapValues { (itemId, entryIds) ->
                entryIds - ticking.filter { it.itemId == itemId && it.key !in failed }.map { it.entryId }.toSet()
            }
            val completedLists = mutableSetOf<String>()
            openAfter().filterValues { it.isEmpty() }.keys.forEach { itemId ->
                val completed = attempt("Completing list $itemId in $spaceId") { items.complete(spaceId, itemId, null) }
                // Trying again ticks its entries once more, to the same value, and then completes it.
                if (completed.isFailure) failed += ticking.filter { it.itemId == itemId }.map { it.key }
                else completedLists += itemId
            }
            form.value = requireNotNull(form.value).let {
                if (failed.isEmpty()) {
                    it.copy(bought = null, closed = true)
                } else {
                    // What was ticked is done; what the user left out stays in the sheet, as they left it.
                    val remaining = offer.entries.filter { entry -> entry.key !in offer.ticked || entry.key in failed }
                    // A list already completed is done: the retry must not complete it again.
                    val open = openAfter().filterKeys { id -> id !in completedLists }
                    it.copy(bought = BoughtOffer(remaining, failed.toSet(), failed = true, open = open))
                }
            }
        }
    }

    /** The expense is already saved: leaving the suggestion only leaves the lists as they were. */
    fun dismissBought() {
        if (form.value?.bought?.applying != false) return
        form.value = form.value?.copy(bought = null, closed = true)
    }

    /**
     * The write, and then, if [offer] finds something, the receipt's bought entries instead of closing. Looking for
     * them only decorates a saved expense: when it fails the screen closes as it would without them.
     */
    private fun submit(
        state: ExpenseUiState,
        description: String,
        offer: suspend () -> BoughtOffer? = { null },
        write: suspend () -> Unit,
    ) {
        form.value = state.copy(submitting = true, failed = false)
        viewModelScope.launch {
            val result = attempt(description, write)
            val bought = if (result.isSuccess) {
                attempt("Looking for the bought entries of a receipt in $spaceId", offer).getOrNull()
            } else {
                null
            }
            form.value = requireNotNull(form.value).copy(
                submitting = false,
                failed = result.isFailure,
                closed = result.isSuccess && bought == null,
                bought = bought,
            )
        }
    }
}
