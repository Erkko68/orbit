package com.orbit.app.feature.item

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.orbit.app.core.Load
import com.orbit.app.core.PlanDraft
import com.orbit.app.core.asLoad
import com.orbit.app.core.membersOrYou
import com.orbit.app.core.navigation.decodePlannedCost
import com.orbit.app.core.attempt
import com.orbit.app.core.orOnFailure
import com.orbit.app.core.valueOrNull
import com.orbit.app.domain.model.Assignment
import com.orbit.app.domain.model.Checklist
import com.orbit.app.domain.model.ChecklistEntry
import com.orbit.app.domain.model.DEFAULT_CURRENCY
import com.orbit.app.domain.model.Effort
import com.orbit.app.domain.model.ITEM_TITLE_MAX_LENGTH
import com.orbit.app.domain.model.Item
import com.orbit.app.domain.model.ItemModules
import com.orbit.app.domain.model.Member
import com.orbit.app.domain.model.ModuleType
import com.orbit.app.domain.model.NewItem
import com.orbit.app.domain.model.Permissions
import com.orbit.app.domain.model.Recurrence
import com.orbit.app.domain.model.Reminder
import com.orbit.app.domain.model.ReminderRepeat
import com.orbit.app.domain.model.Schedule
import com.orbit.app.domain.repository.AuthRepository
import com.orbit.app.domain.usecase.rolledForward
import com.orbit.app.domain.repository.ItemRepository
import com.orbit.app.domain.repository.SpaceRepository
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/** How long a ticked entry stays where it is, so the tick is seen before the row moves. */
private val ENTRY_SETTLE = 450.milliseconds

/**
 * One item, or with an empty [itemId] a new one. A new item keeps everything here, in any order, until [create] writes
 * it; leaving before that leaves nothing behind. A written item saves each change at once.
 *
 * With a [proposalId] it is a proposal of the assistant's plan under review (#75): a new item filled in from it, whose
 * Done hands it back to the [plan] instead of writing it, and whose delete takes it out of the plan. Its space may not
 * exist yet (an empty [spaceId]): then the user is its only member, and it has no cost, which needs a ledger. With
 * [quickAdd] the proposal is the one item a quick add proposed (#93): a new item filled in from it, which Create writes.
 */
class ItemViewModel(
    private val spaceId: String,
    private val itemId: String,
    private val proposalId: String,
    private val items: ItemRepository,
    spaces: SpaceRepository,
    auth: AuthRepository,
    private val plan: PlanDraft,
    date: String = "",
    quickAdd: Boolean = false,
) : ViewModel() {
    private val isNew = itemId.isEmpty()
    private val proposing = proposalId.isNotEmpty() && !quickAdd
    private val proposal = plan.review.value?.proposals?.firstOrNull { it.id == proposalId }?.item

    /** What the user is doing on the screen. The rest stays empty: [uiState] fills it from the repositories. */
    private val form = MutableStateFlow(
        ItemUiState(
            isNew = isNew,
            proposing = proposing,
            costShown = spaceId.isNotEmpty(),
            titleDraft = proposal?.title,
            descriptionDraft = proposal?.description,
        ),
    )

    /** The modules of the new item, until it is created. One made from a day of Calendar, the ISO [date], starts on it (#332). */
    private val draft = MutableStateFlow(
        proposal?.modules ?: ItemModules().let {
            if (isNew && !proposing && date.isNotEmpty()) it.with(Schedule(LocalDate.parse(date))) else it
        },
    )
    private val retries = Channel<Unit>(Channel.CONFLATED)

    private val item: Flow<Load<Item?>> = if (isNew) {
        flowOf(Load.Loaded(null))
    } else {
        items.observeItems(spaceId).map { all -> all.firstOrNull { it.id == itemId } }
            .asLoad("Loading item $itemId in space $spaceId", retries)
    }

    /** Only decorates the item, so a failed read leaves no space name and unknown members. */
    private val context = combine(
        spaces.observeSpaces().orOnFailure("Loading the spaces", emptyList()),
        spaces.membersOrYou(spaceId, auth).orOnFailure("Loading the members of $spaceId", emptyList()),
        auth.session,
    ) { all, members, user ->
        val space = all.firstOrNull { it.id == spaceId }
        val role = members.firstOrNull { it.userId == user?.id }?.role
        ItemContext(
            space?.name, members, user?.id, space?.currency ?: DEFAULT_CURRENCY,
            (space?.permissions ?: Permissions()).forRole(role),
        )
    }.onStart { emit(ItemContext()) }

    val uiState: StateFlow<ItemUiState> = combine(item, context, form, draft) { load, context, form, draft ->
        val loaded = load.valueOrNull
        form.copy(
            title = loaded?.title.orEmpty(),
            createdBy = loaded?.createdBy,
            description = loaded?.description,
            status = loaded?.status ?: form.status,
            costCharged = loaded?.costExpenseId != null,
            modules = (loaded?.modules ?: draft).all,
            loading = load == Load.Loading,
            loadFailed = load == Load.Failed,
            notFound = (!isNew && load is Load.Loaded && loaded == null) || (proposalId.isNotEmpty() && proposal == null),
            spaceName = context.spaceName,
            currency = context.currency,
            memberNames = context.members.associate { it.userId to it.displayName },
            members = context.members,
            currentUserId = context.currentUserId,
            may = context.may,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ItemUiState(isNew = isNew, loading = !isNew))

    fun retry() {
        if (uiState.value.loadFailed) retries.trySend(Unit)
    }

    /**
     * Writes the new item with everything given to it, then the screen closes. A failure keeps it all. A proposal goes
     * back to the plan instead, accepted, and nothing is written.
     */
    fun create() {
        val state = uiState.value
        if (!state.canCreate) return
        val item = NewItem(
            title = state.shownTitle.trim().take(ITEM_TITLE_MAX_LENGTH),
            description = state.descriptionDraft?.trim()?.ifEmpty { null },
            modules = draft.value,
        )
        if (proposing) {
            plan.update { it.edit(proposalId, item) }
            form.update { it.copy(created = true) }
            return
        }
        submit(onSuccess = { form.update { it.copy(created = true) } }) { items.create(spaceId, item) }
    }

    /** A recurring item moves to its next date and stays open (ADR 0011). */
    fun complete() {
        if (uiState.value.canComplete) submit { items.complete(spaceId, itemId, modules().rolledForward(today())) }
    }

    fun reopen() {
        if (uiState.value.canDo) submit { items.reopen(spaceId, itemId) }
    }

    fun openEffort() {
        if (!uiState.value.canSubmit) return
        form.update {
            it.copy(
                editingEffort = true,
                effortDraft = uiState.value.effort?.points ?: 1,
                removingEffort = false,
                failed = false
            )
        }
    }

    fun dismissEffort() = form.update { it.copy(editingEffort = false) }

    fun selectEffort(points: Int) {
        if (points in Effort.POINTS && !form.value.submitting) form.update {
            it.copy(
                effortDraft = points,
                removingEffort = false,
                failed = false
            )
        }
    }

    fun clearEffort() {
        if (!form.value.submitting) form.update { it.copy(removingEffort = true, failed = false) }
    }

    fun saveEffort() {
        val state = uiState.value
        if (!state.editingEffort || !state.canSaveEffort) return
        val effort = Effort(state.effortDraft)
        if (isNew) {
            draft.update { if (state.removingEffort) it.without(ModuleType.EFFORT) else it.with(effort) }
            form.update { it.copy(editingEffort = false) }
            return
        }
        submit(onSuccess = { form.update { it.copy(editingEffort = false) } }) {
            if (state.removingEffort) items.removeModule(spaceId, itemId, ModuleType.EFFORT)
            else items.setModule(spaceId, itemId, effort)
        }
    }

    /** A new item's cost, planned on the expense screen: kept with the rest of it until Create (#300). */
    fun planCost(plannedCost: String) {
        if (!isNew || !uiState.value.may.expenses) return
        val cost = decodePlannedCost(plannedCost)
        draft.update { if (cost == null) it.without(ModuleType.COST) else it.with(cost) }
    }

    fun onTitleChange(text: String) = form.update { it.copy(titleDraft = text, failed = false) }

    fun onDescriptionChange(text: String) = form.update { it.copy(descriptionDraft = text, failed = false) }

    /**
     * Saves what was typed on a written item, in one go whichever field the user left. A blank title goes back to the
     * one it had, and a failure keeps the text. A new item keeps it all until it is created.
     */
    fun saveDrafts() {
        if (isNew || !uiState.value.canEdit) return
        val current = uiState.value
        val title = form.value.titleDraft?.trim()?.take(ITEM_TITLE_MAX_LENGTH)
        val description = form.value.descriptionDraft?.trim()
        val renames = !title.isNullOrEmpty() && title != current.title
        val describes = description != null && description != current.description.orEmpty()
        // Only what was saved: the user may already be typing in the other field.
        val forgetSaved = {
            form.update {
                it.copy(
                    titleDraft = it.titleDraft.takeUnless { draft -> draft?.trim()?.take(ITEM_TITLE_MAX_LENGTH) == title },
                    descriptionDraft = it.descriptionDraft.takeUnless { draft -> draft?.trim() == description },
                )
            }
        }
        if (!renames && !describes) {
            forgetSaved()
            return
        }
        quickly(onSuccess = forgetSaved) {
            if (renames) items.rename(spaceId, itemId, title.orEmpty())
            if (describes) items.setDescription(spaceId, itemId, description.ifEmpty { null })
        }
    }

    fun openDelete() {
        if (uiState.value.canDelete) form.update { it.copy(confirmingDelete = true, failed = false) }
    }

    fun dismissDelete() = form.update { it.copy(confirmingDelete = false) }

    /** Deletes the item for everyone, or takes a proposal out of the plan. */
    fun deleteItem() {
        if (!uiState.value.canDelete) return
        if (proposing) {
            plan.update { it.remove(proposalId) }
            form.update { it.copy(deleted = true) }
            return
        }
        submit(onSuccess = { form.update { it.copy(deleted = true) } }) { items.delete(spaceId, itemId) }
    }

    /** A reminder counts back from a date, so there is nothing to open without one. */
    fun openReminder() {
        if (uiState.value.canSubmit && uiState.value.showsReminder) {
            val reminder = uiState.value.reminder ?: Reminder(emptyList())
            form.update {
                it.copy(
                    editingReminder = true,
                    reminderDraft = reminder,
                    addingReminder = false,
                    failed = false
                )
            }
        }
    }

    fun dismissReminder() {
        form.update {
            it.copy(
                editingReminder = false,
                reminderDraft = Reminder(emptyList()),
                addingReminder = false,
                customReminder = CustomDuration()
            )
        }
    }

    fun openAddReminder() = form.update { it.copy(addingReminder = true, customReminder = CustomDuration(), failed = false) }

    fun closeAddReminder() = form.update { it.copy(addingReminder = false) }

    /** Adds the moment to the list, which the sheet then shows again. */
    fun addReminderOffset(offset: Duration) {
        if (!uiState.value.canSaveReminder) return
        form.update { it.copy(addingReminder = false) }
        setReminderOffsets(uiState.value.reminderOffsets + offset)
    }

    /** Takes a moment off the draft list; Save confirms its removal. */
    fun removeReminderOffset(offset: Duration) = setReminderOffsets(uiState.value.reminderOffsets - offset)

    fun onCustomReminderAmountChange(amount: Int) = updateCustomReminder { it.copy(amount = amount) }

    fun selectCustomReminderUnit(unit: DurationUnit) = updateCustomReminder { it.copy(unit = unit) }

    /** Adds the moment on the wheels. */
    fun addCustomReminder() = form.value.customReminder.length?.let(::addReminderOffset)

    /** Changes only the sheet's draft. */
    private fun setReminderOffsets(offsets: List<Duration>) {
        if (!uiState.value.canSaveReminder) return
        form.update {
            it.copy(
                reminderDraft = it.reminderDraft.copy(offsets = offsets.distinct().sorted()),
                failed = false
            )
        }
    }

    fun selectReminderRepeat(repeat: ReminderRepeat?) {
        if (!uiState.value.canSaveReminder) return
        form.update { it.copy(reminderDraft = it.reminderDraft.copy(repeat = repeat), failed = false) }
    }

    fun saveReminder() {
        if (!uiState.value.canSaveReminder) return
        val value = form.value.reminderDraft
        val reminder = value.takeIf { it.offsets.isNotEmpty() || it.repeat != null }
        val previous = uiState.value.reminder
        val hadReminders = previous != null && (previous.offsets.isNotEmpty() || previous.repeat != null)
        val first = !hadReminders && reminder != null
        val success = {
            form.update {
                it.copy(
                    editingReminder = false,
                    addingReminder = false,
                    reminderDraft = Reminder(emptyList()),
                    customReminder = CustomDuration(),
                    askNotifications = it.askNotifications || first
                )
            }; Unit
        }
        if (isNew) {
            edit(
                local = { if (reminder == null) it.without(ModuleType.REMINDER) else it.with(reminder) },
                onSuccess = success
            ) {}
        } else {
            submit(onSuccess = success) {
                if (reminder == null) items.removeModule(spaceId, itemId, ModuleType.REMINDER)
                else items.setModule(spaceId, itemId, reminder)
            }
        }
    }

    /** The user allowed notifications, or not: the reminder stays either way. */
    fun onNotificationsAnswered() = form.update { it.copy(askNotifications = false) }

    fun openMemberPicker() {
        if (uiState.value.canEdit) form.update { it.copy(pickingMember = true, failed = false) }
    }

    fun dismissMemberPicker() = form.update { it.copy(pickingMember = false, failed = false) }

    /** Gives the item to a member too, or takes it off them. Only space members can be picked. */
    fun toggleAssignee(memberId: String) {
        val current = uiState.value
        if (memberId !in current.memberNames) return
        if (!current.assignsOthers && memberId != current.currentUserId) return
        current.rotation?.let { return addToRotation(it, memberId) }
        val picked = current.assigneeIds
        val next = if (memberId in picked) picked - memberId else picked + memberId
        setAssignment(if (next.isEmpty()) null else Assignment.ToMembers(next))
    }

    /**
     * Makes the members take turns, or has them stop: the one whose turn it is keeps the item. A rotation starts on the
     * members who have it, or on everyone when fewer than two do, with the first of them having the turn.
     */
    fun toggleRotation() {
        val state = uiState.value
        if (!state.assignsOthers) return
        val rotating = state.rotation
        if (rotating != null) {
            setAssignment(Assignment.ToMembers(rotating.assigneeIds))
            return
        }
        val everyone = state.memberFaces.map { it.id }
        val picked = everyone.filter { it in state.assigneeIds }
        val order = if (picked.size >= 2) picked else listOfNotNull(picked.firstOrNull()) + everyone.filter { it !in picked }
        if (order.size < 2) return
        setAssignment(Assignment.Rotation(order, order.first()))
    }

    /** Gives [memberId], who is in the rotation, the turn now. */
    fun giveTurn(memberId: String) {
        val rotation = uiState.value.rotation?.takeIf { uiState.value.assignsOthers } ?: return
        if (memberId in rotation.order && memberId != rotation.current) setAssignment(rotation.copy(current = memberId))
    }

    /** Moves [memberId] one place earlier in the order, or one later when [later]. */
    fun moveInRotation(memberId: String, later: Boolean) {
        val rotation = uiState.value.rotation?.takeIf { uiState.value.assignsOthers } ?: return
        val from = rotation.order.indexOf(memberId)
        val to = if (later) from + 1 else from - 1
        if (from < 0 || to !in rotation.order.indices) return
        val order = rotation.order.toMutableList().also { it[from] = it[to]; it[to] = memberId }
        setAssignment(rotation.copy(order = order))
    }

    private fun addToRotation(rotation: Assignment.Rotation, memberId: String) {
        if (memberId !in rotation.order) setAssignment(rotation.copy(order = rotation.order + memberId))
    }

    /** Makes the item anyone's, or nobody's if it already was. */
    fun toggleAnyone() {
        if (uiState.value.assignsOthers) setAssignment(if (uiState.value.isAnyones) null else Assignment.Anyone)
    }

    private fun setAssignment(assignment: Assignment?) = edit(
        local = { if (assignment == null) it.without(ModuleType.ASSIGNMENT) else it.with(assignment) },
    ) {
        if (assignment == null) {
            items.removeModule(spaceId, itemId, ModuleType.ASSIGNMENT)
        } else {
            items.setModule(spaceId, itemId, assignment)
        }
    }

    /** Opens the schedule's editor on what it holds now, or on today for an item without one. */
    fun editSchedule() {
        if (!uiState.value.canEdit) return
        val today = today()
        val state = uiState.value
        val schedule = state.schedule ?: Schedule(date = today)
        form.update { it.copy(scheduleEditor = ScheduleEditor.of(schedule, state.recurrence, today), failed = false) }
    }

    /** Takes the date off the item, and with it the reminder and the repeat that need one. */
    fun removeSchedule() {
        val hasReminder = uiState.value.reminder != null
        val hasRecurrence = uiState.value.recurrence != null
        form.update { it.copy(scheduleEditor = null) }
        edit(local = { it.without(ModuleType.REMINDER).without(ModuleType.RECURRENCE).without(ModuleType.SCHEDULE) }) {
            if (hasReminder) items.removeModule(spaceId, itemId, ModuleType.REMINDER)
            if (hasRecurrence) items.removeModule(spaceId, itemId, ModuleType.RECURRENCE)
            items.removeModule(spaceId, itemId, ModuleType.SCHEDULE)
        }
    }

    fun dismissScheduleEditor() = form.update { it.copy(scheduleEditor = null) }

    fun setScheduleWindow(window: Boolean) = updateEditor { it.copy(window = window) }

    fun pickScheduleDate(which: ScheduleDate) = updateEditor { it.copy(picking = which) }

    fun dismissScheduleDatePicker() = updateEditor { it.copy(picking = null) }

    fun pickScheduleTime() = updateEditor { it.copy(pickingTime = true) }

    fun dismissScheduleTimePicker() = updateEditor { it.copy(pickingTime = false) }

    fun onScheduleTimePicked(hour: Int, minute: Int) = updateEditor {
        it.copy(time = "${hour.twoDigits()}:${minute.twoDigits()}", pickingTime = false)
    }

    /** Leaves the item without a time, so it is due at any point of its day. */
    fun clearScheduleTime() = updateEditor { it.copy(time = "", pickingTime = false) }

    fun openRepeat() = updateEditor { it.copy(editingRepeat = true) }

    fun closeRepeat() = updateEditor { it.copy(editingRepeat = false) }

    /** Repeats in one of the usual ways, or not at all, and goes back to the schedule. */
    fun pickRepeat(recurrence: Recurrence?) = updateEditor { it.withRecurrence(recurrence).copy(editingRepeat = false) }

    /** Opens the wheels, on weeks when it does not repeat yet. */
    fun openCustomRepeat() = updateEditor { it.copy(customRepeat = true, repeat = it.repeat ?: RepeatUnit.WEEKS) }

    fun closeCustomRepeat() = updateEditor { it.copy(customRepeat = false) }

    /** Keeps the repeat on the wheels and goes back to the schedule. */
    fun finishCustomRepeat() = updateEditor { it.copy(customRepeat = false, editingRepeat = false) }

    fun selectRepeatUnit(unit: RepeatUnit) = updateEditor { it.copy(repeat = unit) }

    fun onRepeatEveryChange(every: Int) = updateEditor { it.copy(repeatEvery = every.coerceAtLeast(1)) }

    fun toggleRepeatWeekday(day: DayOfWeek) = updateEditor { it.withWeekdayToggled(day) }

    /** Repeats for good, with no last day, and leaves the calendar. */
    fun clearRepeatUntil() = updateEditor { it.copy(repeatUntil = null, picking = null) }

    fun onDurationHoursChange(hours: Int) = updateEditor { it.copy(durationHours = hours) }

    fun onDurationMinutesChange(minutes: Int) = updateEditor { it.copy(durationMinutes = minutes) }

    fun onScheduleDatePicked(day: LocalDate) = updateEditor { it.withPicked(day) }

    /** Keeps the edited schedule and its repeat and closes the editor; a failure keeps it open with what was typed. */
    fun saveSchedule() {
        if (!uiState.value.canSaveSchedule) return
        val editor = form.value.scheduleEditor ?: return
        val schedule = editor.schedule ?: return
        val recurrence = editor.recurrence
        val hadRecurrence = uiState.value.recurrence != null
        edit(
            local = { modules ->
                modules.with(schedule).let { if (recurrence == null) it.without(ModuleType.RECURRENCE) else it.with(recurrence) }
            },
            onSuccess = { form.update { it.copy(scheduleEditor = null) } },
        ) {
            items.setModule(spaceId, itemId, schedule)
            if (recurrence != null) {
                items.setModule(spaceId, itemId, recurrence)
            } else if (hadRecurrence) {
                items.removeModule(spaceId, itemId, ModuleType.RECURRENCE)
            }
        }
    }

    fun editChecklistEntry(entryId: String) {
        if (!uiState.value.canEdit) return
        val entry = entries().firstOrNull { it.id == entryId } ?: return
        form.update { it.copy(checklistEditor = ChecklistEditor.of(entry), failed = false) }
    }

    fun dismissChecklistEditor() = form.update { it.copy(checklistEditor = null) }

    fun onChecklistTextChange(text: String) = updateChecklistEditor { it.copy(text = text) }

    fun onChecklistQuantityChange(quantity: String) = updateChecklistEditor { it.copy(quantity = quantity) }

    fun saveChecklistEntry() {
        if (!uiState.value.canSaveChecklist) return
        val editor = form.value.checklistEditor ?: return
        if (entries().none { it.id == editor.entryId }) return
        val text = editor.text.trim()
        edit(
            local = { modules ->
                modules.withEntries { all ->
                    all.map { if (it.id == editor.entryId) it.copy(text = text, quantity = editor.quantityValue) else it }
                }
            },
            onSuccess = { form.update { it.copy(checklistEditor = null) } },
        ) { items.updateEntry(spaceId, itemId, editor.entryId, text, editor.quantityValue) }
    }

    fun onNewEntryChange(text: String) = form.update { it.copy(newEntry = text, failed = false) }

    /** Adds what was typed and clears the field at once, ready for the next one. A failure puts the text back. */
    fun addNewEntry() {
        if (!uiState.value.canAddEntry) return
        val text = form.value.newEntry.trim()
        val order = entries().nextOrder()
        form.update { it.copy(newEntry = "") }
        edit(
            allowed = uiState.value.does,
            local = { modules -> modules.withEntries { it + ChecklistEntry("entry-$order", text, order = order) } },
            onFailure = { form.update { it.copy(newEntry = it.newEntry.ifEmpty { text }) } },
        ) {
            items.addEntry(spaceId, itemId, text, null, order)
            if (uiState.value.isDone) items.reopen(spaceId, itemId)
        }
    }

    fun removeChecklistEntry() {
        val entryId = form.value.checklistEditor?.entryId ?: return
        if (entries().none { it.id == entryId }) return
        edit(
            local = { modules -> modules.withEntries { all -> all.filterNot { it.id == entryId } } },
            onSuccess = { form.update { it.copy(checklistEditor = null) } },
        ) {
            items.removeEntry(spaceId, itemId, entryId)
            settleStatus(entries().filterNot { it.id == entryId })
        }
    }

    /** The entry ticks at once and moves in the list a moment later, so it reads as one motion. */
    fun toggleChecklistEntry(entryId: String) {
        if (!uiState.value.does) return
        val entry = entries().firstOrNull { it.id == entryId } ?: return
        form.update { it.copy(settling = it.settling + (entryId to entry.checked)) }
        viewModelScope.launch {
            delay(ENTRY_SETTLE)
            form.update { it.copy(settling = it.settling - entryId) }
        }
        val toggled: (List<ChecklistEntry>) -> List<ChecklistEntry> = { all ->
            all.map { if (it.id == entryId) it.copy(checked = !entry.checked) else it }
        }
        edit(local = { it.withEntries(toggled) }, allowed = uiState.value.does) {
            items.setEntryChecked(spaceId, itemId, entryId, !entry.checked)
            settleStatus(toggled(entries()))
        }
    }

    /** A checklist finishes the item: all of it ticked is done, and anything left opens it again (ADR 0008). */
    private suspend fun settleStatus(entries: List<ChecklistEntry>) {
        val finished = entries.isNotEmpty() && entries.all { it.checked }
        val done = uiState.value.isDone
        // ponytail: a finished list closes even when it recurs; rolling it forward needs its entries unticked too.
        if (finished && !done) items.complete(spaceId, itemId, null)
        if (!finished && done) items.reopen(spaceId, itemId)
    }

    private fun modules(): ItemModules = uiState.value.modules.fold(ItemModules(), ItemModules::with)

    private fun today() = Clock.System.todayIn(TimeZone.currentSystemDefault())

    private fun entries(): List<ChecklistEntry> =
        uiState.value.modules.filterIsInstance<Checklist>().firstOrNull()?.entries.orEmpty()

    private fun ItemModules.withEntries(change: (List<ChecklistEntry>) -> List<ChecklistEntry>): ItemModules =
        with(Checklist(change(checklist?.entries.orEmpty())))

    private fun Int.twoDigits(): String = toString().padStart(2, '0')

    private fun List<ChecklistEntry>.nextOrder(): Int =
        mapIndexed { index, entry -> entry.order ?: index }.maxOrNull()?.plus(1) ?: 0

    private fun updateCustomReminder(change: (CustomDuration) -> CustomDuration) = form.update {
        it.copy(customReminder = change(it.customReminder), failed = false)
    }

    private fun updateChecklistEditor(change: (ChecklistEditor) -> ChecklistEditor) = form.update {
        it.copy(checklistEditor = it.checklistEditor?.let(change), failed = false)
    }

    private fun updateEditor(change: (ScheduleEditor) -> ScheduleEditor) = form.update {
        it.copy(scheduleEditor = it.scheduleEditor?.let(change), failed = false)
    }

    /**
     * A change to the modules: the new item keeps it in [draft] through [local], a written one saves it with [write].
     * Planning the item is [allowed] by default; ticking or adding to its checklist only needs doing it (ADR 0022).
     */
    private fun edit(
        local: (ItemModules) -> ItemModules,
        onSuccess: () -> Unit = {},
        onFailure: () -> Unit = {},
        allowed: Boolean = uiState.value.plans,
        write: suspend () -> Unit,
    ) {
        if (!uiState.value.loaded || !allowed) return
        if (isNew) {
            draft.update(local)
            onSuccess()
        } else {
            quickly(onSuccess, onFailure, write)
        }
    }

    /** For what holds the screen until it is written, such as Create or Mark done, so it cannot run twice. */
    private fun submit(onSuccess: () -> Unit = {}, write: suspend () -> Unit) {
        if (!uiState.value.loaded || form.value.submitting) return
        form.update { it.copy(submitting = true, failed = false) }
        viewModelScope.launch {
            val result = attempt("Changing item $itemId in space $spaceId") { write() }
            result.onSuccess { onSuccess() }
            form.update { it.copy(submitting = false, failed = result.isFailure) }
        }
    }

    /**
     * For what is tapped several times in a row: ticking entries, picking people. A write can take the server a moment,
     * and these set a value rather than add one, so unlike [submit] this holds nothing back in the meantime.
     */
    private fun quickly(onSuccess: () -> Unit = {}, onFailure: () -> Unit = {}, write: suspend () -> Unit) {
        form.update { it.copy(failed = false) }
        viewModelScope.launch {
            attempt("Changing item $itemId in space $spaceId") { write() }
                .onSuccess { onSuccess() }
                .onFailure {
                    onFailure()
                    form.update { it.copy(failed = true) }
                }
        }
    }

    private data class ItemContext(
        val spaceName: String? = null,
        val members: List<Member> = emptyList(),
        val currentUserId: String? = null,
        val currency: String = DEFAULT_CURRENCY,
        val may: Permissions = Permissions().forRole(null),
    )
}
