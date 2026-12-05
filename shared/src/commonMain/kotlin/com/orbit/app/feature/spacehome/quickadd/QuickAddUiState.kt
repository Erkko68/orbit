package com.orbit.app.feature.spacehome.quickadd

import com.orbit.app.domain.model.AssistantError
import kotlinx.datetime.LocalDate

/** The longest line quick add sends, as the assistant server takes it (#93). */
const val QUICK_ADD_MAX_LENGTH = 300

/** Where the user goes once the assistant proposed items: one opens in the item form, several on the review board. */
sealed interface QuickAddResult {
    data class One(val proposalId: String) : QuickAddResult

    data object Several : QuickAddResult
}

data class QuickAddUiState(
    /** The user accepted what the assistant sends (#71): until then the consent notice is shown, and nothing is sent. */
    val consented: Boolean = false,
    /** The line to turn into items. */
    val text: String = "",
    /** The assistant is reading the line. */
    val sending: Boolean = false,
    /** Why the assistant did not answer. Cleared by the next edit or attempt. */
    val error: AssistantError? = null,
    /** The day a spent quota gives the assistant back, on this phone's calendar, when the server said. */
    val quotaResetsOn: LocalDate? = null,
    /** The assistant found nothing to add in the line. Cleared by the next edit or attempt. */
    val nothingFound: Boolean = false,
    /** The proposals are in the plan under review: the screen opens them. Null until then. */
    val result: QuickAddResult? = null,
) {
    /** A refusal (quota, switched off) only leaves the manual path: sending again changes nothing. */
    val canSend: Boolean get() = consented && text.isNotBlank() && !sending && error?.retryable != false

    /** The manual path is offered once the assistant could not help. */
    val offersManual: Boolean get() = error != null || nothingFound
}
