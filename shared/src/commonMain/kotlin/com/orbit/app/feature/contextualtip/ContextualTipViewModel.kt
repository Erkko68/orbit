package com.orbit.app.feature.contextualtip

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.orbit.app.core.attempt
import com.orbit.app.core.orOnFailure
import com.orbit.app.domain.repository.AuthRepository
import com.orbit.app.domain.repository.ContextualTip
import com.orbit.app.domain.repository.ContextualTipRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class ContextualTipViewModel(
    private val tip: ContextualTip,
    auth: AuthRepository,
    private val tips: ContextualTipRepository,
) : ViewModel() {
    private val dismissing = MutableStateFlow<String?>(null)
    private val dismissFailed = MutableStateFlow<String?>(null)
    private val eligibleUser = auth.session.map { it?.id }.distinctUntilChanged().flatMapLatest { userId ->
        if (userId == null) flowOf(null) else tips.observeDismissed(userId, tip)
            .orOnFailure("Reading contextual tip preference", true)
            .map { dismissed -> userId.takeUnless { dismissed } }
    }

    val uiState: StateFlow<ContextualTipUiState> =
        combine(eligibleUser, dismissing, dismissFailed) { userId, writing, failed ->
            ContextualTipUiState(
                userId = userId,
                dismissing = writing != null,
                dismissFailed = userId != null && userId == failed,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ContextualTipUiState())

    fun dismiss() {
        val userId = uiState.value.userId ?: return
        if (!dismissing.compareAndSet(null, userId)) return
        dismissFailed.value = null
        viewModelScope.launch {
            try {
                if (attempt("Dismissing contextual tip") { tips.dismiss(userId, tip) }.isFailure) {
                    dismissFailed.value = userId
                }
            } finally {
                dismissing.value = null
            }
        }
    }
}
