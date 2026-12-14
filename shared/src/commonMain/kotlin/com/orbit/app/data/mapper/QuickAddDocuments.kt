package com.orbit.app.data.mapper

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/* Quick add (#93) on the assistant server, in the callable shape the interview speaks too. */

/** The version of `quickadd.v<n>.json` this app reads. */
internal const val QUICK_ADD_VERSION = 1

@Serializable
internal data class QuickAddRequest(val data: QuickAddRequestData)

/**
 * The user's line and the space it is for. Members go by name only: the server gives each a handle by its place in
 * [members] (`m1`, the user, first).
 */
@Serializable
internal data class QuickAddRequestData(
    val text: String,
    val language: String,
    val today: String,
    val space: String,
    val members: List<InterviewMemberDocument>,
    val items: List<String>,
    val conversation: List<ChatLineDocument>,
)

/** A message of the conversation a follow-up comes after (#385), oldest first. */
@Serializable
internal data class ChatLineDocument(val mine: Boolean, val text: String)

/** One entry of `quickadd.v1.json`: an `item.v1.json` proposal, read like a plan's, and what it costs. */
@Serializable
internal data class QuickAddProposalDocument(val item: JsonElement, val cost: QuickAddCostDocument? = null)

/** The amount in cents, and the handle of who pays when the line said. */
@Serializable
internal data class QuickAddCostDocument(val amountCents: Long, val paidBy: String? = null)
