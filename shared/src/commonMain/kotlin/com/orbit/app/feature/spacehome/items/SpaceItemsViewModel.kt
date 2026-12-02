package com.orbit.app.feature.spacehome.items

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.orbit.app.core.asLoad
import com.orbit.app.core.attempt
import com.orbit.app.core.initialsOf
import com.orbit.app.core.Load
import com.orbit.app.core.orOnFailure
import com.orbit.app.core.valueOrNull
import com.orbit.app.domain.model.Assignment
import com.orbit.app.domain.model.doableBy
import com.orbit.app.domain.model.editableBy
import com.orbit.app.domain.model.Item
import com.orbit.app.domain.model.ItemStatus
import com.orbit.app.domain.model.Member
import com.orbit.app.domain.model.Permissions
import com.orbit.app.domain.repository.AuthRepository
import com.orbit.app.domain.repository.ItemRepository
import com.orbit.app.domain.repository.SpaceRepository
import com.orbit.app.domain.usecase.ItemKindFilter
import com.orbit.app.domain.usecase.ItemMemberFilter
import com.orbit.app.domain.usecase.rolledForward
import com.orbit.app.feature.item.ItemFace
import com.orbit.app.feature.spacehome.filterFaces
import com.orbit.app.feature.spacehome.ItemFilterPicker
import com.orbit.app.feature.spacehome.ItemFiltersUiState
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import kotlinx.datetime.toLocalDateTime

/** The Tasks destination of a space: its items, the filter over them and what is the user's to do next. */
class SpaceItemsViewModel(
    private val spaceId: String,
    private val items: ItemRepository,
    spaces: SpaceRepository,
    auth: AuthRepository,
) : ViewModel() {
    private val filters = MutableStateFlow(ItemFiltersUiState())
    private val actionFailed = MutableStateFlow(false)
    private val submitting = MutableStateFlow(false)
    private val showingDone = MutableStateFlow(false)
    private val retries = Channel<Unit>(Channel.CONFLATED)

    // Earlier completions of a recurring item only add rows to Done: a failed read must not hide the items (#341).
    private val completions = flow { emitAll(items.observeRecentCompletions(spaceId, Instant.fromEpochSeconds(0))) }
        .onStart { emit(emptyList()) }
        .orOnFailure("Loading completed occurrences of $spaceId", emptyList())

    // Members only decorate the rows: a slow or failed read must not hide the items.
    private val memberIds = flow { emitAll(spaces.observeMembers(spaceId)) }
        .onStart { emit(emptyList()) }
        .orOnFailure("Loading assignees for items in space $spaceId", emptyList())

    // What the user may do with each row (ADR 0022). Unread, it allows nothing, and the rules agree.
    private val permissions = flow { emitAll(spaces.observeSpaces()) }
        .map { all -> all.firstOrNull { it.id == spaceId }?.permissions ?: Permissions() }
        .onStart { emit(Permissions()) }
        .orOnFailure("Loading the permissions of $spaceId", Permissions())

    private val request = combine(filters, actionFailed, submitting, showingDone) { filters, failed, busy, done ->
        Request(filters, failed, busy, done)
    }

    val uiState: StateFlow<SpaceItemsUiState> = combine(
        items.observeItems(spaceId).asLoad("Loading the items of $spaceId", retries),
        completions,
        request,
        combine(memberIds, permissions, ::Pair),
        auth.session,
    ) { load, completionList, request, (members, permissions), user ->
        val may = permissions.forRole(members.firstOrNull { it.userId == user?.id }?.role)
        fun row(item: Item) = toSpaceItem(item, members).allowing(item, user?.id, may)
        val visible = load.valueOrNull.orEmpty().filter { request.filters.selection.matches(it, user?.id) }
        val turn = visible.nextTurn(user?.id)
        val completions = completionList.filterNot { it.reopened }
            .sortedByDescending { it.completedAt }
        val completedOccurrences = visible.filter { it.status is ItemStatus.Open && it.modules.recurrence != null }
            .flatMap { item ->
                completions.filter { it.itemId == item.id }.map { completion ->
                    row(item).copy(
                        done = true,
                        completionId = completion.id,
                        completedOn = completion.completedAt.toLocalDateTime(TimeZone.currentSystemDefault()).date,
                        dueDate = null,
                        dueTime = null,
                        checklist = null,
                    )
                }
            }
        SpaceItemsUiState(
            filters = request.filters.copy(members = members.filterFaces()),
            loading = load == Load.Loading,
            loadFailed = load == Load.Failed,
            items = visible.filter { it.id != turn?.id }.map { item ->
                val row = row(item)
                if (item.status is ItemStatus.Done && item.modules.recurrence != null) {
                    row.copy(
                        completedOn = completions.firstOrNull { it.itemId == item.id }?.completedAt
                            ?.toLocalDateTime(TimeZone.currentSystemDefault())?.date
                    )
                } else row
            } + completedOccurrences,
            turn = turn?.let(::row),
            userInitials = initialsOf(user?.displayName.orEmpty()),
            userPhotoUrl = user?.photoUrl,
            today = Clock.System.todayIn(TimeZone.currentSystemDefault()),
            failed = request.failed,
            submitting = request.submitting,
            showingDone = request.showingDone,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SpaceItemsUiState(loading = true))

    fun selectMemberFilter(member: ItemMemberFilter) {
        filters.value =
            filters.value.copy(
                selection = filters.value.selection.copy(member = member),
                picker = filters.value.picker.takeIf { it == ItemFilterPicker.ALL })
    }

    fun selectKind(kind: ItemKindFilter) {
        filters.value = filters.value.copy(
            selection = filters.value.selection.copy(kind = kind),
            picker = filters.value.picker.takeIf { it == ItemFilterPicker.ALL })
    }

    fun openMemberPicker() {
        filters.value = filters.value.copy(picker = ItemFilterPicker.PERSON)
    }

    fun openKindPicker() {
        filters.value = filters.value.copy(picker = ItemFilterPicker.KIND)
    }

    fun dismissFilters() {
        filters.value = filters.value.copy(picker = null)
    }

    /** Folds the Done section away, or unfolds it. */
    fun toggleDoneSection() = showingDone.update { !it }

    /** A recurring item moves to its next date and stays open (ADR 0011). */
    fun complete(itemId: String) = submit("Completing item $itemId in space $spaceId") {
        val item = items.observeItems(spaceId).first().firstOrNull { it.id == itemId }
        val today = Clock.System.todayIn(TimeZone.currentSystemDefault())
        items.complete(spaceId, itemId, item?.modules?.rolledForward(today))
    }

    fun reopen(itemId: String) = submit("Reopening item $itemId in space $spaceId") {
        items.reopen(spaceId, itemId)
    }

    /** Only on a row the user may do (ADR 0022): the rules refuse the rest. */
    fun toggleDone(itemId: String, done: Boolean) {
        if (uiState.value.items.none { it.id == itemId && it.canDo }) return
        if (done) complete(itemId) else reopen(itemId)
    }

    /**
     * Finishes what the turn card shows, for everyone it is assigned to: the card moves on to the next turn, and
     * the finished item is undone from the Done section like any other (#293).
     */
    fun finishTurn() {
        uiState.value.turn?.let { complete(it.id) }
    }

    fun retry() {
        if (uiState.value.loadFailed) retries.trySend(Unit)
    }

    private fun submit(description: String, write: suspend () -> Unit) {
        if (submitting.value) return
        submitting.value = true
        actionFailed.value = false
        viewModelScope.launch {
            try {
                val result = attempt(description, write)
                actionFailed.value = result.isFailure
            } finally {
                submitting.value = false
            }
        }
    }

    private data class Request(
        val filters: ItemFiltersUiState,
        val failed: Boolean,
        val submitting: Boolean,
        val showingDone: Boolean,
    )
}

/** What [userId] may do with the row of [item], with what the space lets them do. */
internal fun SpaceItem.allowing(item: Item, userId: String?, may: Permissions) =
    copy(canDo = item.doableBy(userId, may), canPlan = item.editableBy(userId, may))

/** The open item assigned to [userId] that is due first. An item without a date comes after any with one. A list is finished by ticking it, so it has no turn. */
private fun List<Item>.nextTurn(userId: String?): Item? = filter {
    userId != null && it.status is ItemStatus.Open && !it.modules.hasEntries && it.modules.isAssignedTo(userId)
}.minWithOrNull(compareBy(nullsLast()) { it.modules.schedule?.deadline })

internal fun toSpaceItem(item: Item, members: List<Member>): SpaceItem {
    val assignment = item.modules.assignment
    val assigneeIds = assignment?.assigneeIds.orEmpty()
    val faces =
        members.mapIndexed { index, member -> ItemFace(member.userId, member.displayName, index, member.photoUrl) }
    return SpaceItem(
        id = item.id,
        title = item.title,
        done = item.status is ItemStatus.Done,
        summary = item.description?.lineSequence()?.firstOrNull { it.isNotBlank() },
        faces = if (assignment == Assignment.Anyone) faces else faces.filter { it.id in assigneeIds },
        dueDate = item.modules.schedule?.deadline,
        dueTime = item.modules.schedule?.time,
        checklist = item.modules.checklist?.entries?.takeIf { it.isNotEmpty() }?.let { entries ->
            SpaceItemChecklist(done = entries.count { it.checked }, total = entries.size)
        },
    )
}
