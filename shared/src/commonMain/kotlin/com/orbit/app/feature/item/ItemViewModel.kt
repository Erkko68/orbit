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
import com.orbit.app.domain.model.AssignmentRecord
import com.orbit.app.domain.model.Checklist
import com.orbit.app.domain.model.ChecklistEntry
import com.orbit.app.domain.model.DEFAULT_CURRENCY
import com.orbit.app.domain.model.ITEM_TITLE_MAX_LENGTH
import com.orbit.app.domain.model.Item
import com.orbit.app.domain.model.ItemModules
import com.orbit.app.domain.model.Member
import com.orbit.app.domain.model.ModuleType
import com.orbit.app.domain.model.NewItem
import com.orbit.app.domain.model.Permissions
import com.orbit.app.domain.model.Recurrence
import com.orbit.app.domain.model.ReminderRepeat
import com.orbit.app.domain.model.Schedule
import com.orbit.app.domain.repository.AuthRepository
import com.orbit.app.domain.usecase.rolledForward
import com.orbit.app.feature.item.assignment.AssignmentDraft
import com.orbit.app.feature.item.checklist.ChecklistDraft
import com.orbit.app.feature.item.checklist.added
import com.orbit.app.feature.item.checklist.edited
import com.orbit.app.feature.item.checklist.nextOrder
import com.orbit.app.feature.item.checklist.withChecked
import com.orbit.app.feature.item.checklist.withEntries
import com.orbit.app.feature.item.checklist.without
import com.orbit.app.feature.item.effort.EffortDraft
import com.orbit.app.feature.item.reminder.DurationUnit
import com.orbit.app.feature.item.reminder.ReminderDraft
import com.orbit.app.feature.item.schedule.RepeatUnit
import com.orbit.app.feature.item.schedule.ScheduleDate
import com.orbit.app.feature.item.schedule.ScheduleDraft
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
            assignmentRecord = loaded?.assignmentRecord ?: AssignmentRecord(),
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

    /** The assignee takes the item someone else gave them (ADR 0025). */
    fun acceptAssignment() {
        if (uiState.value.canReply && uiState.value.mustReply) submit { items.acceptAssignment(spaceId, itemId) }
    }

    /** The assignee refuses it: it goes back to no one, or to the next in the rotation, and whoever gave it is told. */
    fun declineAssignment() {
        if (uiState.value.canReply && uiState.value.canDecline) submit { items.declineAssignment(spaceId, itemId) }
    }

    fun openEffort() {
        if (uiState.value.canSubmit) {
            form.update { it.copy(effortDraft = EffortDraft.of(uiState.value.effort), failed = false) }
        }
    }

    fun dismissEffort() = dismissEditor { it.copy(effortDraft = null) }

    fun selectEffort(points: Int) = updateEffort { it.select(points) }

    fun clearEffort() = updateEffort { it.remove() }

    fun saveEffort() {
        val state = uiState.value
        val effort = state.effortDraft?.takeIf { state.canSaveEffort } ?: return
        val saved = effort.toEffort()
        if (isNew) {
            draft.update { if (saved == null) it.without(ModuleType.EFFORT) else it.with(saved) }
            form.update { it.copy(effortDraft = null) }
            return
        }
        submit(onSuccess = { form.update { it.copy(effortDraft = null) } }) {
            if (saved == null) items.removeModule(spaceId, itemId, ModuleType.EFFORT)
            else items.setModule(spaceId, itemId, saved)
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
        val state = uiState.value
        if (state.canSubmit && state.showsReminder) {
            form.update { it.copy(reminderDraft = ReminderDraft.of(state.reminder), failed = false) }
        }
    }

    fun dismissReminder() = dismissEditor { it.copy(reminderDraft = null) }

    fun openAddReminder() = updateReminder { it.startAdding() }

    fun closeAddReminder() = updateReminder { it.stopAdding() }

    /** Adds the moment to the list, which the sheet then shows again. */
    fun addReminderOffset(offset: Duration) = updateReminder { it.withOffset(offset) }

    /** Takes a moment off the draft list; Save confirms its removal. */
    fun removeReminderOffset(offset: Duration) = updateReminder { it.withoutOffset(offset) }

    fun onCustomReminderAmountChange(amount: Int) = updateReminder { it.withCustomAmount(amount) }

    fun selectCustomReminderUnit(unit: DurationUnit) = updateReminder { it.withCustomUnit(unit) }

    /** Adds the moment on the wheels. */
    fun addCustomReminder() = form.value.reminderDraft?.custom?.length?.let(::addReminderOffset)

    fun selectReminderRepeat(repeat: ReminderRepeat?) = updateReminder { it.withRepeat(repeat) }

    fun saveReminder() {
        val state = uiState.value
        if (!state.canEditReminder) return
        val reminder = form.value.reminderDraft?.toReminder()
        val first = state.reminder?.isSet != true && reminder != null
        val success = {
            form.update { it.copy(reminderDraft = null, askNotifications = it.askNotifications || first) }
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
        val state = uiState.value
        if (state.canSubmit) form.update { it.copy(assignmentDraft = AssignmentDraft(state.assignment), failed = false) }
    }

    fun dismissMemberPicker() = dismissEditor { it.copy(assignmentDraft = null, failed = false) }

    /** The sheet changes only its draft. Permissions still limit who can be picked (ADR 0022). */
    fun toggleAssignee(memberId: String) {
        val state = uiState.value
        if (memberId !in state.memberNames || (!state.assignsOthers && memberId != state.currentUserId)) return
        updateAssignment { it.toggle(memberId) }
    }

    fun toggleRotation() {
        val state = uiState.value
        if (state.assignsOthers) updateAssignment { it.toggleRotation(state.memberFaces.map { face -> face.id }) }
    }

    fun giveTurn(memberId: String) {
        if (uiState.value.assignsOthers) updateAssignment { it.giveTurn(memberId) }
    }

    fun moveInRotation(memberId: String, later: Boolean) {
        if (uiState.value.assignsOthers) updateAssignment { it.move(memberId, later) }
    }

    fun toggleAnyone() {
        if (uiState.value.assignsOthers) updateAssignment { it.toggleAnyone() }
    }

    fun saveAssignment() {
        val state = uiState.value
        if (!state.canSaveAssignment) return
        val assignment = state.assignmentDraft?.assignment
        val close = { form.update { it.copy(assignmentDraft = null) } }
        if (assignment == state.assignment) {
            close()
            return
        }
        edit(
            local = { if (assignment == null) it.without(ModuleType.ASSIGNMENT) else it.with(assignment) },
            onSuccess = close,
            blocking = true,
        ) {
            if (assignment == null) items.removeModule(spaceId, itemId, ModuleType.ASSIGNMENT)
            else items.setModule(spaceId, itemId, assignment)
        }
    }

    /** Opens the schedule's editor on what it holds now, or on today for an item without one. */
    fun editSchedule() {
        if (!uiState.value.canSubmit) return
        val today = today()
        val state = uiState.value
        val schedule = state.schedule ?: Schedule(date = today)
        form.update { it.copy(scheduleDraft = ScheduleDraft.of(schedule, state.recurrence, today), failed = false) }
    }

    /** Takes the date off the item, and with it the reminder and the repeat that need one. */
    fun removeSchedule() {
        if (!uiState.value.canSubmit) return
        val hasReminder = uiState.value.reminder != null
        val hasRecurrence = uiState.value.recurrence != null
        edit(
            local = { it.without(ModuleType.REMINDER).without(ModuleType.RECURRENCE).without(ModuleType.SCHEDULE) },
            onSuccess = { form.update { it.copy(scheduleDraft = null) } },
            blocking = true,
        ) {
            if (hasReminder) items.removeModule(spaceId, itemId, ModuleType.REMINDER)
            if (hasRecurrence) items.removeModule(spaceId, itemId, ModuleType.RECURRENCE)
            items.removeModule(spaceId, itemId, ModuleType.SCHEDULE)
        }
    }

    fun dismissScheduleEditor() = dismissEditor { it.copy(scheduleDraft = null) }

    fun setScheduleWindow(window: Boolean) = updateSchedule { it.withWindow(window) }

    fun pickScheduleDate(which: ScheduleDate) = updateSchedule { it.pickingDate(which) }

    fun dismissScheduleDatePicker() = updateSchedule { it.closeDatePicker() }

    fun pickScheduleTime() = updateSchedule { it.openTimePicker() }

    fun dismissScheduleTimePicker() = updateSchedule { it.closeTimePicker() }

    fun onScheduleTimePicked(hour: Int, minute: Int) = updateSchedule { it.withTime(hour, minute) }

    fun clearScheduleTime() = updateSchedule { it.withoutTime() }

    fun openRepeat() = updateSchedule { it.openRepeat() }

    fun closeRepeat() = updateSchedule { it.closeRepeat() }

    fun pickRepeat(recurrence: Recurrence?) = updateSchedule { it.pickedRepeat(recurrence) }

    fun openCustomRepeat() = updateSchedule { it.openCustomRepeat() }

    fun closeCustomRepeat() = updateSchedule { it.closeCustomRepeat() }

    fun finishCustomRepeat() = updateSchedule { it.finishCustomRepeat() }

    fun selectRepeatUnit(unit: RepeatUnit) = updateSchedule { it.withRepeatUnit(unit) }

    fun onRepeatEveryChange(every: Int) = updateSchedule { it.withRepeatEvery(every) }

    fun toggleRepeatWeekday(day: DayOfWeek) = updateSchedule { it.withWeekdayToggled(day) }

    fun clearRepeatUntil() = updateSchedule { it.withoutRepeatUntil() }

    fun onDurationHoursChange(hours: Int) = updateSchedule { it.withDurationHours(hours) }

    fun onDurationMinutesChange(minutes: Int) = updateSchedule { it.withDurationMinutes(minutes) }

    fun onScheduleDatePicked(day: LocalDate) = updateSchedule { it.withPicked(day) }

    /** Keeps the edited schedule and its repeat and closes the editor; a failure keeps it open with what was typed. */
    fun saveSchedule() {
        if (!uiState.value.canSaveSchedule) return
        val editor = form.value.scheduleDraft ?: return
        val schedule = editor.schedule ?: return
        val recurrence = editor.recurrence
        val hadRecurrence = uiState.value.recurrence != null
        edit(
            local = { modules ->
                modules.with(schedule).let { if (recurrence == null) it.without(ModuleType.RECURRENCE) else it.with(recurrence) }
            },
            onSuccess = { form.update { it.copy(scheduleDraft = null) } },
            blocking = true,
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
        if (!uiState.value.canSubmit) return
        val entry = entries().firstOrNull { it.id == entryId } ?: return
        form.update { it.copy(checklistDraft = it.checklistDraft.edit(entry), failed = false) }
    }

    fun dismissChecklistEditor() = dismissEditor { it.copy(checklistDraft = it.checklistDraft.closeEntry()) }

    fun onChecklistTextChange(text: String) {
        if (!form.value.submitting) updateChecklist { it.withText(text) }
    }

    fun onChecklistQuantityChange(quantity: String) {
        if (!form.value.submitting) updateChecklist { it.withQuantity(quantity) }
    }

    fun saveChecklistEntry() {
        if (!uiState.value.canSaveChecklist) return
        val editing = form.value.checklistDraft.editing ?: return
        if (entries().none { it.id == editing.entryId }) return
        edit(
            local = { modules -> modules.withEntries { it.edited(editing) } },
            onSuccess = { form.update { it.copy(checklistDraft = it.checklistDraft.closeEntry()) } },
            blocking = true,
        ) { items.updateEntry(spaceId, itemId, editing.entryId, editing.text.trim(), editing.quantityValue) }
    }

    fun onNewEntryChange(text: String) = updateChecklist { it.withNewEntry(text) }

    /** Adds what was typed and clears the field at once, ready for the next one. A failure puts the text back. */
    fun addNewEntry() {
        if (!uiState.value.canAddEntry) return
        val text = form.value.checklistDraft.newEntry.trim()
        val order = entries().nextOrder()
        updateChecklist(clearsFailure = false) { it.withoutNewEntry() }
        edit(
            allowed = uiState.value.does,
            local = { modules -> modules.withEntries { it.added(text, order) } },
            onFailure = { updateChecklist(clearsFailure = false) { it.restoringNewEntry(text) } },
        ) {
            items.addEntry(spaceId, itemId, text, null, order)
            if (uiState.value.isDone) items.reopen(spaceId, itemId)
        }
    }

    fun removeChecklistEntry() {
        if (!uiState.value.canSubmit) return
        val entryId = form.value.checklistDraft.editing?.entryId ?: return
        if (entries().none { it.id == entryId }) return
        edit(
            local = { modules -> modules.withEntries { it.without(entryId) } },
            onSuccess = { form.update { it.copy(checklistDraft = it.checklistDraft.closeEntry()) } },
            blocking = true,
        ) {
            items.removeEntry(spaceId, itemId, entryId)
            settleStatus(entries().without(entryId))
        }
    }

    /** The entry ticks at once and moves in the list a moment later, so it reads as one motion. */
    fun toggleChecklistEntry(entryId: String) {
        if (!uiState.value.does) return
        val entry = entries().firstOrNull { it.id == entryId } ?: return
        updateChecklist(clearsFailure = false) { it.ticked(entryId, entry.checked) }
        viewModelScope.launch {
            delay(ENTRY_SETTLE)
            updateChecklist(clearsFailure = false) { it.settled(entryId) }
        }
        edit(local = { it.withEntries { all -> all.withChecked(entryId, !entry.checked) } }, allowed = uiState.value.does) {
            items.setEntryChecked(spaceId, itemId, entryId, !entry.checked)
            settleStatus(entries().withChecked(entryId, !entry.checked))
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

    private fun dismissEditor(change: (ItemUiState) -> ItemUiState) {
        if (!form.value.submitting) form.update { change(it).copy(failed = false) }
    }

    private fun updateAssignment(change: (AssignmentDraft) -> AssignmentDraft) {
        if (!uiState.value.canSubmit) return
        form.update { it.copy(assignmentDraft = it.assignmentDraft?.let(change), failed = false) }
    }

    private fun updateEffort(change: (EffortDraft) -> EffortDraft) {
        if (form.value.submitting) return
        form.update { it.copy(effortDraft = it.effortDraft?.let(change), failed = false) }
    }

    /** Changes only the sheet's draft, once it is open on something that can be changed. */
    private fun updateReminder(change: (ReminderDraft) -> ReminderDraft) {
        if (!uiState.value.canEditReminder) return
        form.update { it.copy(reminderDraft = it.reminderDraft?.let(change), failed = false) }
    }

    /** Typing in the checklist clears a failure, the bookkeeping of the entries ([clearsFailure] off) does not. */
    private fun updateChecklist(clearsFailure: Boolean = true, change: (ChecklistDraft) -> ChecklistDraft) =
        form.update { it.copy(checklistDraft = change(it.checklistDraft), failed = it.failed && !clearsFailure) }

    private fun updateSchedule(change: (ScheduleDraft) -> ScheduleDraft) {
        if (form.value.submitting) return
        form.update { it.copy(scheduleDraft = it.scheduleDraft?.let(change), failed = false) }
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
        blocking: Boolean = false,
        write: suspend () -> Unit,
    ) {
        if (!uiState.value.loaded || !allowed || form.value.submitting) return
        if (isNew) {
            draft.update(local)
            onSuccess()
        } else {
            if (blocking) submit(onSuccess, write) else quickly(onSuccess, onFailure, write)
        }
    }

    /** For what holds the screen until it is written, such as Create or Mark done, so it cannot run twice. */
    private fun submit(onSuccess: () -> Unit = {}, write: suspend () -> Unit) {
        if (!uiState.value.loaded || form.value.submitting) return
        form.update { it.copy(submitting = true, failed = false) }
        viewModelScope.launch {
            try {
                val result = attempt("Changing item $itemId in space $spaceId") { write() }
                result.onSuccess { onSuccess() }
                form.update { it.copy(failed = result.isFailure) }
            } finally {
                form.update { it.copy(submitting = false) }
            }
        }
    }

    /**
     * For what is tapped several times in a row: ticking entries. A write can take the server a moment,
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
