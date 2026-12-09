package com.orbit.app.feature.spacehome.quickadd

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.orbit.app.core.PlanDraft
import com.orbit.app.core.attempt
import com.orbit.app.domain.model.AssistantError
import com.orbit.app.domain.model.AssistantException
import com.orbit.app.domain.model.Plan
import com.orbit.app.domain.repository.AssistantRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/**
 * Quick add in [spaceId] (#93): one line the assistant turns into items. They go into the [plan] under review, as the
 * interview's do, so nothing is saved until the user confirms: one item in the item form, several on the review board.
 */
class QuickAddViewModel(
    private val spaceId: String,
    private val assistant: AssistantRepository,
    private val plan: PlanDraft,
) : ViewModel() {
    private val state = MutableStateFlow(QuickAddUiState())
    val uiState: StateFlow<QuickAddUiState> = state.asStateFlow()
    private var job: Job? = null

    /** The user accepted the consent notice, now or before: the line can be sent. */
    fun onConsent() = state.update { it.copy(consented = true) }

    fun onTextChange(text: String) = state.update {
        if (it.sending) it else it.copy(text = text.take(QUICK_ADD_MAX_LENGTH), error = null, nothingFound = false)
    }

    /** Sends the line, or sends it again after a failure that sending again can fix. */
    fun send() {
        val before = state.value
        if (!before.canSend) return
        state.update { it.copy(sending = true, error = null, quotaResetsOn = null, nothingFound = false) }
        job = viewModelScope.launch {
            attempt("Quick add in space $spaceId") { assistant.quickAdd(spaceId, before.text.trim()) }.fold(
                onSuccess = { items ->
                    if (items.isEmpty()) {
                        state.update { it.copy(sending = false, nothingFound = true) }
                    } else {
                        plan.propose(Plan(space = null, items = items))
                        val proposals = plan.review.value?.proposals.orEmpty()
                        val result = if (proposals.size == 1) QuickAddResult.One(proposals.first().id) else QuickAddResult.Several
                        state.update { it.copy(sending = false, result = result) }
                    }
                },
                onFailure = { failure ->
                    val refusal = failure as? AssistantException
                    val resetsOn = refusal?.resetsAt?.toLocalDateTime(TimeZone.currentSystemDefault())?.date
                    state.update {
                        it.copy(sending = false, error = refusal?.error ?: AssistantError.UNKNOWN, quotaResetsOn = resetsOn)
                    }
                },
            )
        }
    }

    /** The screen opened the proposals, or closed the sheet: the next quick add starts empty, still consented. */
    fun reset() {
        job?.cancel()
        state.update { QuickAddUiState(consented = it.consented) }
    }
}
