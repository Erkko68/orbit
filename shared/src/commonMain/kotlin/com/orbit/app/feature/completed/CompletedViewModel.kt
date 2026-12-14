package com.orbit.app.feature.completed

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.orbit.app.core.Load
import com.orbit.app.core.asLoad
import com.orbit.app.core.attempt
import com.orbit.app.core.decorating
import com.orbit.app.core.today
import com.orbit.app.core.valueOrNull
import com.orbit.app.domain.model.Item
import com.orbit.app.domain.model.ItemStatus
import com.orbit.app.domain.model.Permissions
import com.orbit.app.domain.model.roleOf
import com.orbit.app.domain.repository.AuthRepository
import com.orbit.app.domain.repository.ItemRepository
import com.orbit.app.domain.repository.SpaceRepository
import com.orbit.app.feature.item.faces
import com.orbit.app.feature.spacehome.items.allowing
import com.orbit.app.feature.spacehome.items.toSpaceItem
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.Instant

/** The completed items of [spaceId], which the user may reopen. */
class CompletedViewModel(
    private val spaceId: String,
    private val items: ItemRepository,
    spaces: SpaceRepository,
    auth: AuthRepository,
) : ViewModel() {
    /** The write under way. [uiState] puts the items under it. */
    private val form = MutableStateFlow(CompletedUiState())
    private val retries = Channel<Unit>(Channel.CONFLATED)

    // Earlier completions of a recurring item only add rows: a failed read must not hide the items (#341).
    private val completions = flow { emitAll(items.observeRecentCompletions(spaceId, Instant.fromEpochSeconds(0))) }
        .decorating("Loading completed occurrences of $spaceId", emptyList())

    // Members only decorate the rows: a slow or failed read must not hide the items.
    private val members = flow { emitAll(spaces.observeMembers(spaceId)) }
        .decorating("Loading the members of $spaceId", emptyList())

    // What the user may do with each row (ADR 0022). Unread, it allows nothing, and the rules agree.
    private val permissions = flow { emitAll(spaces.observeSpaces()) }
        .map { all -> all.firstOrNull { it.id == spaceId }?.permissions ?: Permissions() }
        .decorating("Loading the permissions of $spaceId", Permissions())

    val uiState: StateFlow<CompletedUiState> = combine(
        items.observeItems(spaceId).asLoad("Loading the completed items of $spaceId", retries),
        completions,
        form,
        combine(members, permissions, ::Pair),
        auth.session,
    ) { load, completions, form, (members, permissions), user ->
        val may = permissions.forRole(members.roleOf(user?.id))
        val faces = members.faces()
        fun row(item: Item) = toSpaceItem(item, faces).allowing(item, user?.id, may)
        val byItem = completions.filterNot { it.reopened }.groupBy { it.itemId }
        form.copy(
            loading = load == Load.Loading,
            loadFailed = load == Load.Failed,
            items = load.valueOrNull.orEmpty().flatMap { item ->
                when {
                    item.status is ItemStatus.Done -> listOf(row(item))
                    item.modules.recurrence == null -> emptyList()
                    else -> byItem[item.id].orEmpty().map { completion ->
                        row(item).copy(
                            done = true, completionId = completion.id, doneAt = completion.completedAt, checklist = null,
                            doneBy = faces.firstOrNull { it.id == completion.completedBy }?.name,
                        )
                    }
                }
            },
            today = today(),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CompletedUiState(loading = true))

    /** Opens the row, closing the one that was open, or closes it. */
    fun toggleRow(key: String) = form.update { state -> state.copy(openRow = key.takeIf { it != state.openRow }) }

    /** Only a row the user may do (ADR 0022), and never an earlier occurrence: the item is already open. */
    fun reopen(itemId: String) {
        if (form.value.submitting) return
        if (uiState.value.items.none { it.id == itemId && it.canDo && it.completionId == null }) return
        form.update { it.copy(submitting = true, failed = false) }
        viewModelScope.launch {
            try {
                val result = attempt("Reopening item $itemId in space $spaceId") { items.reopen(spaceId, itemId) }
                form.update { it.copy(failed = result.isFailure) }
            } finally {
                form.update { it.copy(submitting = false) }
            }
        }
    }

    fun retry() {
        if (uiState.value.loadFailed) retries.trySend(Unit)
    }
}
