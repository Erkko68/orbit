package com.orbit.app.feature.spacesettings.notifications

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.orbit.app.core.Load
import com.orbit.app.core.asLoad
import com.orbit.app.core.attempt
import com.orbit.app.core.notification.PushTopics
import com.orbit.app.core.valueOrNull
import com.orbit.app.domain.model.NotificationKind
import com.orbit.app.domain.repository.AuthRepository
import com.orbit.app.domain.repository.SpaceRepository
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The signed-in user's two notification switches in a space, for the section of its settings (#103): what others
 * complete and what is assigned to them. Each switch writes at once; the receiving phone applies them (ADR 0019).
 */
class NotificationsViewModel(
    private val spaceId: String,
    private val spaces: SpaceRepository,
    auth: AuthRepository,
    push: PushTopics,
) : ViewModel() {
    private val retries = Channel<Unit>(Channel.CONFLATED)

    /** The write in progress and whether the last one failed. */
    private val write = MutableStateFlow(Write())

    val uiState: StateFlow<NotificationsUiState> = combine(
        spaces.observeMembers(spaceId).asLoad("Loading the notification settings of $spaceId", retries),
        auth.session,
        write,
    ) { load, user, write ->
        val member = load.valueOrNull?.firstOrNull { it.userId == user?.id }
        NotificationsUiState(
            available = push.canReceive,
            loading = load == Load.Loading,
            loadFailed = load == Load.Failed,
            changes = member?.notifyChanges ?: true,
            assignments = member?.notifyAssignments ?: true,
            busy = write.busy,
            failed = write.failed,
        )
    }.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5_000),
        NotificationsUiState(available = push.canReceive),
    )

    fun retry() {
        if (uiState.value.loadFailed) retries.trySend(Unit)
    }

    /** Flips the switch of [kind]. A second flip waits for the write in progress. */
    fun toggle(kind: NotificationKind) {
        val state = uiState.value
        if (!state.enabled || write.value.busy) return
        val on = if (kind == NotificationKind.CHANGES) state.changes else state.assignments
        write.value = Write(busy = true)
        viewModelScope.launch {
            val result = attempt("Turning the $kind notices of $spaceId ${if (on) "off" else "on"}") {
                spaces.setNotification(spaceId, kind, !on)
            }
            write.update { Write(failed = result.isFailure) }
        }
    }

    private data class Write(val busy: Boolean = false, val failed: Boolean = false)
}
