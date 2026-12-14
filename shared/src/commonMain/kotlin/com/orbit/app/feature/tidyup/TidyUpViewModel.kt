package com.orbit.app.feature.tidyup

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.orbit.app.core.Load
import com.orbit.app.core.asLoad
import com.orbit.app.core.attempt
import com.orbit.app.core.valueOrNull
import com.orbit.app.domain.repository.ActivityRepository
import com.orbit.app.domain.repository.AuthRepository
import com.orbit.app.domain.repository.ItemRepository
import com.orbit.app.domain.repository.SpaceRepository
import com.orbit.app.domain.usecase.FORGOTTEN_AFTER
import com.orbit.app.domain.usecase.suggestRemovals
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlin.time.Clock

/**
 * Tidy up in [spaceId] (#96): the items that look forgotten or repeated, found on the phone with [suggestRemovals]. All
 * start ticked, as in a removal the assistant proposes (#89), and confirming deletes the ticked ones in one batch. The
 * reads stay live, so an item someone else uses meanwhile leaves the proposal.
 */
class TidyUpViewModel(
    private val spaceId: String,
    private val items: ItemRepository,
    activity: ActivityRepository,
    spaces: SpaceRepository,
    auth: AuthRepository,
) : ViewModel() {
    /** What the user unticked, and the delete under way. */
    private data class Form(
        val kept: Set<String> = emptySet(),
        val deleting: Boolean = false,
        val deleteFailed: Boolean = false,
        val removed: Boolean = false,
    )

    private val form = MutableStateFlow(Form())
    private val retries = Channel<Unit>(Channel.CONFLATED)

    val uiState: StateFlow<TidyUpUiState> = combine(
        combine(
            items.observeItems(spaceId),
            activity.observeActivity(spaceId, since = Clock.System.now() - FORGOTTEN_AFTER),
            spaces.observeMembers(spaceId),
            auth.session,
        ) { all, history, members, user ->
            suggestRemovals(all, history, members, user?.id, Clock.System.now(), TimeZone.currentSystemDefault())
        }.asLoad("Looking for what to tidy up in $spaceId", retries),
        form,
    ) { suggested, form ->
        TidyUpUiState(
            loading = suggested == Load.Loading,
            loadFailed = suggested == Load.Failed,
            rows = suggested.valueOrNull.orEmpty().map { (item, reason) ->
                TidyUpRow(item.id, item.title, reason, ticked = item.id !in form.kept)
            },
            deleting = form.deleting,
            deleteFailed = form.deleteFailed,
            removed = form.removed,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TidyUpUiState())

    fun retry() {
        if (uiState.value.loadFailed) retries.trySend(Unit)
    }

    /** Ticks or unticks an item: an unticked one stays. */
    fun toggle(itemId: String) = form.update {
        if (it.deleting) it else it.copy(kept = if (itemId in it.kept) it.kept - itemId else it.kept + itemId, deleteFailed = false)
    }

    /** Deletes the ticked items, all in one batch. */
    fun confirm() {
        val current = uiState.value
        if (!current.canDelete || form.value.deleting) return
        val ids = current.rows.filter { it.ticked }.map { it.itemId }
        form.update { it.copy(deleting = true, deleteFailed = false) }
        viewModelScope.launch {
            val deleted = attempt("Tidying up space $spaceId") { items.deleteProposed(spaceId, ids) }.isSuccess
            form.update { it.copy(deleting = false, deleteFailed = !deleted, removed = deleted) }
        }
    }

    /** The sheet closed: the next time starts with everything ticked. */
    fun reset() = form.update { if (it.deleting) it else Form() }
}
