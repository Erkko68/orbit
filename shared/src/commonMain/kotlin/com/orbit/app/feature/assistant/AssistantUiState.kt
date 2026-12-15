package com.orbit.app.feature.assistant

import com.orbit.app.domain.model.AssistantError
import com.orbit.app.domain.model.InterviewQuestion
import com.orbit.app.domain.model.PlanReview
import com.orbit.app.feature.planreview.ProposalRow
import kotlinx.datetime.LocalDate

/**
 * One message of the chat: the assistant's, or the user's ([mine]). An answer with no [text] was skipped; a [decided]
 * one is what the assistant chose for the user. The assistant's may carry a [plan], which the user saves ([saved]) or
 * keeps talking about.
 */
data class ChatMessage(
    val text: String,
    val mine: Boolean,
    val decided: Boolean = false,
    val plan: PlanReview? = null,
    val saved: Boolean = false,
)

/** An item the assistant proposes to delete (#89), and whether it is still ticked to go. */
data class RemovalRow(val itemId: String, val title: String, val reason: String, val ticked: Boolean = true)

data class AssistantUiState(
    /**
     * The user accepted what the assistant sends (#71), which is what turns it on (#112). Until then the page is the
     * notice, with nothing to write in.
     */
    val consented: Boolean = false,
    /** [consented] is read from the profile: until then the page shows neither the notice nor the chat. */
    val consentKnown: Boolean = false,
    /** Their acceptance is being saved: the button waits for it. */
    val accepting: Boolean = false,
    /** Saving their acceptance failed. Cleared by the next attempt. */
    val acceptFailed: Boolean = false,
    /** The assistant asks one question at a time, towards a plan. Off, each message is a line to add. */
    val planning: Boolean = false,
    /** The chat so far, oldest first. */
    val messages: List<ChatMessage> = emptyList(),
    /** The question to answer, the last of [messages]. Null while the assistant works, or when nothing is asked. */
    val question: InterviewQuestion? = null,
    /** The chips picked for [question]. */
    val selected: Set<String> = emptySet(),
    /** What is written in the composer, typed or dictated. */
    val text: String = "",
    /** The assistant is working on its answer. */
    val loading: Boolean = false,
    /** Why it did not answer. Cleared by the next attempt. */
    val error: AssistantError? = null,
    /** The day a spent quota gives the assistant back, on this phone's calendar, when the server said. */
    val quotaResetsOn: LocalDate? = null,
    /** How many questions are answered: Back returns to the last one. */
    val answered: Int = 0,
    /** The proposals of the newest plan that are not left out, as the rows their items get in Tasks. */
    val rows: List<ProposalRow> = emptyList(),
    /** The id of the plan's row that is open, one at a time. */
    val openRow: String? = null,
    val memberNames: Map<String, String> = emptyMap(),
    /** The plan could not be checked against the space: it can still be saved. */
    val checksFailed: Boolean = false,
    /** The space the plan is for: the one it proposes, or the one the chat is about. Unknown while it loads. */
    val spaceName: String? = null,
    val today: LocalDate? = null,
    val saving: Boolean = false,
    /** Saving the plan failed and wrote nothing. Cleared by the next attempt. */
    val saveFailed: Boolean = false,
    /** The space the last plan was saved in. */
    val savedSpaceId: String? = null,
    /** What the assistant proposes to delete, shown in a sheet over the chat (#89). Null when it proposed nothing yet. */
    val removal: List<RemovalRow>? = null,
    /** The ticked items of [removal] are being deleted. */
    val deleting: Boolean = false,
    /** Deleting them failed: nothing was deleted. Cleared by the next attempt or tick. */
    val deleteFailed: Boolean = false,
) {
    /** The newest plan: the only one that can be saved, and what the next message is about until it is. */
    val plan: ChatMessage? get() = messages.lastOrNull { it.plan != null }

    /** How many of the newest plan's proposals the user left out. */
    val leftOut: Int get() = plan?.plan?.let { it.proposals.size - it.accepted.size } ?: 0

    val canSave: Boolean get() = plan?.saved == false && rows.isNotEmpty() && !saving && !loading

    /** How many items confirming the removal deletes. */
    val toDelete: Int get() = removal.orEmpty().count { it.ticked }

    val canDelete: Boolean get() = toDelete > 0 && !deleting

    /** The question waits for the user: they can answer it, skip it or let the assistant decide. */
    val canAct: Boolean get() = question != null && !loading

    val canDecide: Boolean get() = canAct && question?.suggestion != null

    /** Back while nothing is on its way, after a failure too. */
    val canGoBack: Boolean get() = answered > 0 && !loading

    /** The composer takes the user's words: always, but for a question that only takes its chips. */
    val canType: Boolean get() = question?.freeText != false

    /** Between two questions there is nothing to answer: after a failure, Try again or Back go on. */
    val canSend: Boolean
        get() = consented && !loading && !saving && (selected.isNotEmpty() || text.isNotBlank()) &&
                (question != null || answered == 0)

    /**
     * A chat is going and nothing is written or picked: the send button stops it instead. Not while a plan or a
     * removal is being saved, which must finish.
     */
    val canStop: Boolean
        get() = (planning || messages.isNotEmpty()) && text.isBlank() && selected.isEmpty() && !saving && !deleting

    /** Asking again can help: a refusal (quota, switched off) cannot be retried. */
    val canRetry: Boolean get() = error?.retryable == true
}
