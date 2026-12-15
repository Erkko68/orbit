package com.orbit.app.feature.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.orbit.app.core.attempt
import com.orbit.app.core.notification.ReminderSync
import com.orbit.app.core.notification.SpaceTopicSync
import com.orbit.app.domain.repository.AuthRepository
import com.orbit.app.domain.repository.LastSpaceRepository
import com.orbit.app.domain.repository.SpaceRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds

/**
 * Backs the auth gate, decides where the app starts, and keeps the phone's reminders and push topics in step while the
 * app runs.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SessionViewModel(
    auth: AuthRepository,
    private val spaces: SpaceRepository,
    private val lastSpace: LastSpaceRepository,
    private val reminders: ReminderSync,
    topics: SpaceTopicSync,
) : ViewModel() {
    init {
        viewModelScope.launch { reminders.run() }
        viewModelScope.launch { topics.run() }
    }

    fun onResume() = reminders.refresh()

    /**
     * Null until it is known, so neither side of the gate shows too early. Signed in, it is the space the
     * user opened last if they still belong to it, otherwise the list. It is worked out once per sign-in:
     * the screens do not move when the spaces change later.
     */
    val start: StateFlow<SessionStart?> = auth.session
        .map { it != null }
        .distinctUntilChanged()
        .transformLatest { signedIn ->
            if (signedIn) {
                emit(null)
                emit(startOfSignedInUser())
            } else {
                emit(SessionStart.SignedOut)
            }
        }
        .stateIn(viewModelScope, SharingStarted.Lazily, null)

    private suspend fun startOfSignedInUser(): SessionStart {
        val spaceId = lastSpace.lastSpaceId() ?: return SessionStart.Spaces
        val canReopen = attempt("Checking that the last space is active and still belongs to the user") {
            withTimeoutOrNull(SPACES_WAIT) { spaces.observeSpaces().first().any { it.id == spaceId && !it.archived } }
        }.getOrNull()
        return when (canReopen) {
            true -> SessionStart.Space(spaceId)
            false -> {
                lastSpace.forget()
                SessionStart.Spaces
            }
            // The spaces did not arrive in time: the list is a safe start, and the space stays remembered.
            null -> SessionStart.Spaces
        }
    }

    private companion object {
        val SPACES_WAIT = 2.seconds
    }
}
