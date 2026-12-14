package com.orbit.app.testing

import com.orbit.app.domain.model.AdjustedPlan
import com.orbit.app.domain.model.AdjustedProposal
import com.orbit.app.domain.model.ChatLine
import com.orbit.app.domain.model.InterviewAnswer
import com.orbit.app.domain.model.InterviewStep
import com.orbit.app.domain.model.NewItem
import com.orbit.app.domain.model.Proposal
import com.orbit.app.domain.repository.AssistantRepository

/**
 * An assistant that answers with [steps] in order, one per call that does not fail. The call numbered n (from 0)
 * fails with `failures[n]` when there is one. Records the answers each call got in [calls], and its space in [spaceIds].
 * Quick add (#93) answers with [quickAdds] in order the same way, failing with `quickAddFailures[n]`, and records each
 * line in [lines]. A plan adjustment (#88) answers with [adjustments] in order, failing with `adjustFailures[n]`, and
 * records each request in [requests] with the proposals it was sent in [adjusted], and says [replies] in order, or
 * nothing. What a quick add or an adjustment was told of the conversation so far is in [conversations].
 */
internal class ScriptedAssistantRepository(
    private val steps: List<InterviewStep>,
    private val failures: Map<Int, Exception> = emptyMap(),
    private val quickAdds: List<List<NewItem>> = emptyList(),
    private val quickAddFailures: Map<Int, Exception> = emptyMap(),
    private val adjustments: List<List<AdjustedProposal>> = emptyList(),
    private val adjustFailures: Map<Int, Exception> = emptyMap(),
    private val replies: List<String> = emptyList(),
) : AssistantRepository {
    private var next = 0
    private var nextQuickAdd = 0
    private var nextAdjustment = 0

    val calls = mutableListOf<List<InterviewAnswer>>()
    val spaceIds = mutableListOf<String>()
    val lines = mutableListOf<String>()
    val requests = mutableListOf<String>()
    val adjusted = mutableListOf<List<Proposal>>()
    val conversations = mutableListOf<List<ChatLine>>()

    override suspend fun nextStep(spaceId: String, answers: List<InterviewAnswer>): InterviewStep {
        val failure = failures[calls.size]
        calls += answers
        spaceIds += spaceId
        if (failure != null) throw failure
        return steps[next++]
    }

    override suspend fun quickAdd(spaceId: String, text: String, conversation: List<ChatLine>): List<NewItem> {
        val failure = quickAddFailures[lines.size]
        lines += text
        conversations += conversation
        spaceIds += spaceId
        if (failure != null) throw failure
        return quickAdds[nextQuickAdd++]
    }

    override suspend fun adjustPlan(
        spaceId: String,
        proposals: List<Proposal>,
        text: String,
        conversation: List<ChatLine>,
    ): AdjustedPlan {
        val failure = adjustFailures[requests.size]
        requests += text
        conversations += conversation
        adjusted += proposals
        spaceIds += spaceId
        if (failure != null) throw failure
        return AdjustedPlan(adjustments[nextAdjustment], replies.getOrNull(nextAdjustment)).also { nextAdjustment++ }
    }
}
