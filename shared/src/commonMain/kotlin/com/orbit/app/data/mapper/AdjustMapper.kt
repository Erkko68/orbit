package com.orbit.app.data.mapper

import com.orbit.app.domain.model.AdjustedProposal
import com.orbit.app.domain.model.Proposal
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

private val json = Json { ignoreUnknownKeys = true }

/**
 * The body of `POST /adjust-plan` for the user's [text] (#88), about the [proposals] under review and the space in
 * [context]. [members] are the uids behind the context's member names, in the same order.
 */
internal fun adjustRequest(
    text: String,
    proposals: List<Proposal>,
    context: InterviewContext,
    members: List<String>,
): String = json.encodeToString(
    AdjustRequest.serializer(),
    AdjustRequest(
        AdjustRequestData(
            text = text,
            language = context.language,
            today = context.today.toString(),
            newSpace = context.newSpace,
            space = context.spaceName,
            members = context.memberNames.mapIndexed { index, name -> InterviewMemberDocument(name.ifBlank { "Member ${index + 1}" }) },
            items = context.itemTitles,
            proposals = proposals.map { proposalDocument(it.item, members) },
        ),
    ),
)

/**
 * The adjusted plan in the server's reply, or the [AssistantException][com.orbit.app.domain.model.AssistantException]
 * it stands for. [members] are the uids the request names, in the order of their handles, and [sent] the proposals it
 * sent, in the order of theirs (`p1` first).
 */
internal fun adjustedProposals(body: String, members: List<String>, sent: List<Proposal>): List<AdjustedProposal> =
    adjustedOf(callableResult(body, JsonObject.serializer()), members, sent)
