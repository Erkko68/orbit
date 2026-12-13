package com.orbit.app.feature.planreview

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.orbit.app.core.PlanDraft
import com.orbit.app.core.Load
import com.orbit.app.core.asLoad
import com.orbit.app.core.valueOrNull
import com.orbit.app.core.attempt
import com.orbit.app.core.membersOrYou
import com.orbit.app.core.orOnFailure
import com.orbit.app.domain.model.AssistantError
import com.orbit.app.domain.model.AssistantException
import com.orbit.app.domain.model.Item
import com.orbit.app.domain.model.ItemStatus
import com.orbit.app.domain.model.Proposal
import com.orbit.app.domain.repository.AssistantRepository
import com.orbit.app.domain.repository.AuthRepository
import com.orbit.app.domain.repository.PlanRepository
import com.orbit.app.domain.repository.ItemRepository
import com.orbit.app.domain.usecase.checkPlan
import com.orbit.app.domain.repository.SpaceRepository
import com.orbit.app.feature.assistant.dictation.DictatedText
import com.orbit.app.feature.spacehome.items.toSpaceItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * The review board of the assistant's plan (#75), for [spaceId], or for the space the plan proposes when it is empty.
 * It changes the [plan] in memory only, until the user confirms the summary: then [plans] saves the accepted proposals
 * (#76). The user can also ask the [assistant] for a change in their own words (#88), and the board marks what it
 * changed. Members and open items also supply advisory domain checks; failed checks can be retried without
 * preventing the user from confirming.
 */
class PlanReviewViewModel(
    private val spaceId: String,
    private val plan: PlanDraft,
    private val plans: PlanRepository,
    private val assistant: AssistantRepository,
    spaces: SpaceRepository,
    auth: AuthRepository,
    items: ItemRepository,
) : ViewModel() {
    private val today = Clock.System.todayIn(TimeZone.currentSystemDefault())

    /** The board's own part of the state: the request for a change, the summary, the save and its outcome. */
    private val confirmation = MutableStateFlow(PlanReviewUiState())

    private val dictated = DictatedText()
    private val memberRetries = Channel<Unit>(Channel.CONFLATED)
    private val itemRetries = Channel<Unit>(Channel.CONFLATED)
    private val checks = combine(
        spaces.membersOrYou(spaceId, auth).asLoad("Loading members for plan checks", memberRetries),
        (if (spaceId.isEmpty()) flowOf(emptyList()) else items.observeItems(spaceId))
            .asLoad("Loading items for plan checks", itemRetries),
    ) { members, existing -> members to existing }

    val uiState: StateFlow<PlanReviewUiState> = combine(
        plan.review,
        checks,
        spaces.observeSpaces().onStart { emit(emptyList()) }.orOnFailure("Loading the spaces", emptyList()),
        confirmation,
    ) { review, checks, all, confirm ->
        val members = checks.first.valueOrNull.orEmpty()
        val warnings = if (checks.first is Load.Loaded && checks.second is Load.Loaded) {
            checkPlan(review?.current.orEmpty(), checks.second.valueOrNull.orEmpty(), members)
        } else emptyMap()
        confirm.copy(
            missing = review == null,
            spaceName = review?.space?.name ?: all.firstOrNull { it.id == spaceId }?.name,
            proposals = review?.proposals.orEmpty().map {
                ProposalRow(toSpaceItem(it.asItem(), members), it.accepted, it.change, warnings[it.id].orEmpty())
            },
            memberNames = members.associate { it.userId to it.displayName },
            checksLoading = checks.first == Load.Loading || checks.second == Load.Loading,
            checksFailed = checks.first == Load.Failed || checks.second == Load.Failed,
            today = today,
            newSpace = spaceId.isEmpty(),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlanReviewUiState())

    fun retryChecks() {
        if (uiState.value.checksFailed) {
            memberRetries.trySend(Unit)
            itemRetries.trySend(Unit)
        }
    }

    /** Accepts the proposal, or takes the acceptance back. */
    fun toggleAccepted(id: String) = plan.update { review ->
        review.accept(id, review.proposals.none { it.id == id && it.accepted })
    }

    fun acceptAll() = plan.update { it.acceptAll() }

    fun onRequestChange(text: String) {
        if (confirmation.value.adjusting) return
        dictated.typed(text)
        confirmation.update { it.copy(request = text.take(ADJUST_MAX_LENGTH), adjustError = null) }
    }

    fun onDictationStart() = dictated.start(confirmation.value.request)

    fun onDictation(heard: String) {
        if (confirmation.value.adjusting) return
        confirmation.update { it.copy(request = dictated.heard(heard).take(ADJUST_MAX_LENGTH), adjustError = null) }
    }

    /** Asks the assistant for the change the user wrote. The board then marks what was added, changed or removed. */
    fun adjust() {
        val proposals = plan.review.value?.current.orEmpty()
        val current = confirmation.value
        val request = current.request.trim()
        if (proposals.isEmpty() || request.isEmpty() || current.adjusting || current.saving) return
        if (current.adjustError?.retryable == false) return
        confirmation.update { it.copy(adjusting = true, adjustError = null) }
        viewModelScope.launch {
            attempt("Adjusting the plan for space $spaceId") { assistant.adjustPlan(spaceId, proposals, request) }
                .onSuccess { adjusted ->
                    plan.update { it.adjust(adjusted) }
                    dictated.typed("")
                    confirmation.update { it.copy(adjusting = false, request = "") }
                }
                .onFailure { failure ->
                    val error = (failure as? AssistantException)?.error ?: AssistantError.UNKNOWN
                    confirmation.update { it.copy(adjusting = false, adjustError = error) }
                }
        }
    }

    /** Shows the summary of what confirming creates. */
    fun openConfirm() {
        if (plan.review.value?.accepted.orEmpty().isEmpty() || confirmation.value.adjusting) return
        confirmation.update { it.copy(confirming = true, saveFailed = false) }
    }

    fun closeConfirm() {
        if (!confirmation.value.saving) confirmation.update { it.copy(confirming = false, saveFailed = false) }
    }

    /** Saves the accepted proposals, and the new space if the plan makes one, all at once. */
    fun confirm() {
        val review = plan.review.value ?: return
        val current = confirmation.value
        if (review.accepted.isEmpty() || current.saving || current.savedSpaceId != null) return
        confirmation.update { it.copy(saving = true, saveFailed = false) }
        viewModelScope.launch {
            attempt("Confirming the plan") { plans.confirm(spaceId, review) }
                .onSuccess { id ->
                    confirmation.update {
                        it.copy(
                            saving = false,
                            confirming = false,
                            savedSpaceId = id
                        )
                    }
                }
                .onFailure { confirmation.update { it.copy(saving = false, saveFailed = true) } }
        }
    }
}

/** The item a proposal would create, as Tasks would show it: still open, by nobody yet. */
private fun Proposal.asItem() = Item(
    id = id,
    title = item.title,
    description = item.description,
    status = ItemStatus.Open,
    createdBy = "",
    createdAt = Instant.DISTANT_PAST,
    modules = item.modules,
)
