package com.orbit.app.feature.spacehome.items

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.orbit.app.core.Load
import com.orbit.app.core.asLoad
import com.orbit.app.core.attempt
import com.orbit.app.core.decorating
import com.orbit.app.core.today
import com.orbit.app.core.valueOrNull
import com.orbit.app.domain.model.Assignment
import com.orbit.app.domain.model.Completion
import com.orbit.app.domain.model.Item
import com.orbit.app.domain.model.ItemStatus
import com.orbit.app.domain.model.Member
import com.orbit.app.domain.model.Permissions
import com.orbit.app.domain.model.doableBy
import com.orbit.app.domain.model.roleOf
import com.orbit.app.domain.repository.AuthRepository
import com.orbit.app.domain.repository.ItemRepository
import com.orbit.app.domain.repository.SpaceRepository
import com.orbit.app.domain.usecase.DateRange
import com.orbit.app.domain.usecase.ItemKindFilter
import com.orbit.app.domain.usecase.MemberFilter
import com.orbit.app.domain.usecase.nextTurn
import com.orbit.app.domain.usecase.rolledForward
import com.orbit.app.feature.item.ItemFace
import com.orbit.app.feature.item.faces
import com.orbit.app.feature.spacehome.calendar.CalendarMonth
import com.orbit.app.feature.spacehome.filterFaces
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.plus

/** The Tasks destination of a space: its open items as a list or on a calendar, and the filter over both. */
@OptIn(ExperimentalCoroutinesApi::class)
class SpaceItemsViewModel(
    private val spaceId: String,
    private val items: ItemRepository,
    spaces: SpaceRepository,
    auth: AuthRepository,
) : ViewModel() {
    /** What the user picked and the write under way. [uiState] puts the items under it. */
    private val form = MutableStateFlow(SpaceItemsUiState())
    private val retries = Channel<Unit>(Channel.CONFLATED)

    // What was completed on a past day decorates the calendar: a failed read leaves it out rather than hiding the items.
    private val completions = form.map { it.calendar.selected }.distinctUntilChanged()
        .flatMapLatest { day -> completionsOn(day) }

    // Members only decorate the rows: a slow or failed read must not hide the items.
    private val members = flow { emitAll(spaces.observeMembers(spaceId)) }
        .decorating("Loading assignees for items in space $spaceId", emptyList())

    // What the user may do with each row (ADR 0022). Unread, it allows nothing, and the rules agree.
    private val space = flow { emitAll(spaces.observeSpaces()) }
        .map { all -> all.firstOrNull { it.id == spaceId } }
        .decorating("Loading the permissions of $spaceId", null)

    val uiState: StateFlow<SpaceItemsUiState> = combine(
        items.observeItems(spaceId).asLoad("Loading the items of $spaceId", retries),
        completions,
        form,
        combine(members, space, ::Pair),
        auth.session,
    ) { load, completions, form, (members, space), user ->
        val may = (space?.permissions ?: Permissions()).forRole(members.roleOf(user?.id))
        val archived = space?.archived == true
        val faces = members.faces()
        val today = today()
        fun row(item: Item) = toSpaceItem(item, faces).allowing(item, user?.id, may, archived)
            .copy(
                nextUp = item.nextUp(members, today)?.let { next -> faces.firstOrNull { it.id == next }?.name },
            )
        val all = load.valueOrNull.orEmpty()
        val visible = all.filter { form.filters.selection.matches(it, user?.id, today) }
        val open = visible.filter { it.status is ItemStatus.Open }
        // Shown checked, even when a recurring item went on to its next date and is open again.
        val done = completions.distinctBy { it.itemId }.mapNotNull { completion ->
            visible.firstOrNull { it.id == completion.itemId }
                ?.copy(status = ItemStatus.Done(completion.completedBy, completion.completedAt))
        }
        form.copy(
            archived = archived,
            filters = form.filters.copy(members = members.filterFaces()),
            loading = load == Load.Loading,
            loadFailed = load == Load.Failed,
            items = open.map(::row),
            hasAny = all.isNotEmpty(),
            rotationTurn = open.any { item ->
                item.modules.assignment is Assignment.Rotation && user != null && item.modules.isAssignedTo(user.id)
            },
            calendar = form.calendar.filled(open, done, visible, today, ::row),
            today = today,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SpaceItemsUiState(loading = true))

    /** From the list to the calendar, or back. */
    fun switchView() = form.update { it.copy(onCalendar = !it.onCalendar, openRow = null) }

    /** Opens the row, closing the one that was open, or closes it. */
    fun toggleRow(key: String) = form.update { state -> state.copy(openRow = key.takeIf { it != state.openRow }) }

    fun selectMemberFilter(member: MemberFilter) = form.update { it.copy(filters = it.filters.selectMember(member)) }

    fun selectKind(kind: ItemKindFilter) = form.update { it.copy(filters = it.filters.selectKind(kind)) }

    fun selectRange(range: DateRange) = form.update { it.copy(filters = it.filters.selectRange(range)) }

    fun openFilters() = form.update { it.copy(filters = it.filters.copy(open = true)) }

    fun dismissFilters() = form.update { it.copy(filters = it.filters.copy(open = false)) }

    fun selectDay(day: LocalDate) = form.update { it.copy(calendar = it.calendar.copy(selected = day)) }

    fun previousMonth() = form.update { it.copy(calendar = it.calendar.moved(-1, today())) }

    fun nextMonth() = form.update { it.copy(calendar = it.calendar.moved(1, today())) }

    /** Back to the current month, with today picked. */
    fun goToToday() = form.update { it.copy(calendar = CalendarMonth()) }

    /**
     * Only a row the user may do (ADR 0022): the rules refuse the rest. A recurring item moves to its next date and stays
     * open (ADR 0011).
     */
    fun complete(itemId: String) {
        val row = uiState.value.items.firstOrNull { it.id == itemId && it.canDo } ?: return
        write("Completing item $itemId in space $spaceId", JustDone(itemId, canUndo = row.recurrence == null)) {
            val item = items.observeItems(spaceId).first().firstOrNull { it.id == itemId }
            items.complete(spaceId, itemId, item?.modules?.rolledForward(today()))
        }
    }

    /** Opens again what was just marked as done. */
    fun undo() {
        val done = form.value.justDone?.takeIf { it.canUndo } ?: return
        write("Reopening item ${done.itemId} in space $spaceId", null) { items.reopen(spaceId, done.itemId) }
    }

    fun dismissNotice() = form.update { it.copy(justDone = null) }

    /** One write at a time, with [done] announced once it works. */
    private fun write(what: String, done: JustDone?, action: suspend () -> Unit) {
        if (uiState.value.archived || form.value.submitting) return
        form.update { it.copy(submitting = true, failed = false, justDone = null) }
        viewModelScope.launch {
            try {
                val result = attempt(what) { action() }
                form.update {
                    if (result.isSuccess) it.copy(justDone = done, openRow = null) else it.copy(failed = true)
                }
            } finally {
                form.update { it.copy(submitting = false) }
            }
        }
    }

    fun retry() {
        if (uiState.value.loadFailed) retries.trySend(Unit)
    }

    /** The completions made on [day], when it is in the past: today and what comes have none to show. */
    private fun completionsOn(day: LocalDate): Flow<List<Completion>> {
        if (day >= today()) return flowOf(emptyList())
        val zone = TimeZone.currentSystemDefault()
        val end = day.plus(1, DateTimeUnit.DAY).atStartOfDayIn(zone)
        return flow { emitAll(items.observeRecentCompletions(spaceId, day.atStartOfDayIn(zone))) }
            .map { all -> all.filter { !it.reopened && it.completedAt < end } }
            .decorating("Loading what was completed on $day in $spaceId", emptyList())
    }
}

/** Who has the item after it is done this time, as completing it decides (ADR 0015). Null when its turns do not move. */
private fun Item.nextUp(members: List<Member>, today: LocalDate): String? {
    val rotation = modules.assignment as? Assignment.Rotation ?: return null
    // A fair turn depends on the latest space-wide effort, including who actually completes this occurrence.
    if (modules.fairTurns) return null
    return modules.rolledForward(today)?.let { nextTurn(rotation, members, it.date) }
}

/** What [userId] may do with the row of [item], with what the space lets them do. */
internal fun SpaceItem.allowing(item: Item, userId: String?, may: Permissions, archived: Boolean) =
    copy(canDo = !archived && item.doableBy(userId, may))

/** The row of [item], with who has it among the [faces] of the members. */
internal fun toSpaceItem(item: Item, faces: List<ItemFace>): SpaceItem {
    val assignment = item.modules.assignment
    val assigneeIds = assignment?.assigneeIds.orEmpty()
    return SpaceItem(
        id = item.id,
        title = item.title,
        description = item.description?.trim()?.ifEmpty { null },
        done = item.status is ItemStatus.Done,
        doneAt = (item.status as? ItemStatus.Done)?.at,
        doneBy = (item.status as? ItemStatus.Done)?.let { done -> faces.firstOrNull { it.id == done.by }?.name },
        faces = if (assignment == Assignment.Anyone) faces else faces.filter { it.id in assigneeIds },
        dueDate = item.modules.schedule?.deadline,
        dueTime = item.modules.schedule?.time,
        recurrence = item.modules.recurrence,
        checklist = item.modules.checklist?.entries?.takeIf { it.isNotEmpty() }?.let { entries ->
            SpaceItemChecklist(left = entries.filterNot { it.checked }.map { it.text }, total = entries.size)
        },
    )
}
