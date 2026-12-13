package com.orbit.app.feature.planreview

import com.orbit.app.domain.model.AssistantError
import com.orbit.app.domain.model.ProposalChange
import com.orbit.app.domain.usecase.PlanWarning
import com.orbit.app.feature.spacehome.items.SpaceItem
import kotlinx.datetime.LocalDate

/** The longest request for a change the assistant server takes (#88). */
const val ADJUST_MAX_LENGTH = 300

/** A proposal as the row its item gets in Tasks, whether the user accepted it, and how the last change marked it. */
data class ProposalRow(
    val item: SpaceItem,
    val accepted: Boolean,
    val change: ProposalChange? = null,
    val warnings: List<PlanWarning> = emptyList(),
) {
    /** Removed by the last change: its check keeps it after all. */
    val removed: Boolean get() = change == ProposalChange.REMOVED
}

/**
 * The assistant's plan under review (#75): its proposals, each accepted, edited or removed. Nothing is written until
 * the user confirms the summary (#76).
 */
data class PlanReviewUiState(
    /** There is no plan to review: it was never made, or the app was closed in between. */
    val missing: Boolean = false,
    /** The space the plan is for: the one it proposes, or the one it was asked from. Unknown while it loads. */
    val spaceName: String? = null,
    val proposals: List<ProposalRow> = emptyList(),
    val memberNames: Map<String, String> = emptyMap(),
    val checksLoading: Boolean = true,
    val checksFailed: Boolean = false,
    /** Today, for the rows' due dates. */
    val today: LocalDate? = null,
    /** The plan makes a new space, rather than adding to [spaceName]. */
    val newSpace: Boolean = false,
    /** The summary of what confirming creates is open. */
    val confirming: Boolean = false,
    val saving: Boolean = false,
    /** Saving failed and wrote nothing. Cleared by the next attempt. */
    val saveFailed: Boolean = false,
    /** Saved: the screen opens this space. */
    val savedSpaceId: String? = null,
    /** What the user asks the assistant to change in the plan (#88), typed or dictated. */
    val request: String = "",
    /** The assistant is changing the plan. */
    val adjusting: Boolean = false,
    /** Why the assistant did not change the plan. Cleared by the next edit or attempt. */
    val adjustError: AssistantError? = null,
) {
    val acceptedCount: Int get() = proposals.count { it.accepted }
    val canAcceptAll: Boolean get() = proposals.any { !it.accepted && !it.removed }
    val canConfirm: Boolean get() = acceptedCount > 0 && !saving && !adjusting

    /** A refusal (quota, switched off) leaves only the manual path: editing the proposals one by one. */
    val canAdjust: Boolean
        get() = request.isNotBlank() && !adjusting && !saving && proposals.isNotEmpty() && adjustError?.retryable != false

    /** Nothing left to review: the plan is gone, or every proposal was removed. */
    val empty: Boolean get() = missing || proposals.isEmpty()
}
