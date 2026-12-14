package com.orbit.app.domain.repository

import com.orbit.app.domain.model.AdjustedPlan
import com.orbit.app.domain.model.ChatLine
import com.orbit.app.domain.model.InterviewAnswer
import com.orbit.app.domain.model.InterviewStep
import com.orbit.app.domain.model.NewItem
import com.orbit.app.domain.model.Proposal

/** The assistant on our own server (ADR 0007). It only proposes: nothing it returns is saved here. */
interface AssistantRepository {
    /**
     * The next step of the interview for [spaceId], or for a new space when it is empty, given every [answers] so far,
     * none for the first question: the server keeps no state between calls (#64), so each call sends the space's
     * members and items too (#66). Throws an [com.orbit.app.domain.model.AssistantException] when it does not answer.
     */
    suspend fun nextStep(spaceId: String, answers: List<InterviewAnswer>): InterviewStep

    /**
     * The items one line of the user's [text] asks for in [spaceId] (#93), checked like a plan's and none when it asks
     * for nothing the assistant understood. [conversation] is what was said before it, oldest first, so the line can
     * refer to it (#385). Throws an [com.orbit.app.domain.model.AssistantException] when it does not
     * answer.
     */
    suspend fun quickAdd(spaceId: String, text: String, conversation: List<ChatLine>): List<NewItem>

    /**
     * The [proposals] of the plan under review for [spaceId] (empty for a new space) with the change the user's [text]
     * asks for (#88), after the [conversation] so far, oldest first: each kept, changed or left out, and new ones added,
     * with the assistant's reply. Checked like a plan's. Throws an
     * [com.orbit.app.domain.model.AssistantException] when the assistant does not answer.
     */
    suspend fun adjustPlan(
        spaceId: String,
        proposals: List<Proposal>,
        text: String,
        conversation: List<ChatLine>,
    ): AdjustedPlan
}
