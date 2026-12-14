package com.orbit.app.data.mapper

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/* Plan adjustments (#88) on the assistant server, in the callable shape the interview speaks too. */

/** The version of `adjustment.v<n>.json` this app reads. */
internal const val ADJUSTMENT_VERSION = 1

@Serializable
internal data class AdjustRequest(val data: AdjustRequestData)

/**
 * The user's request, the plan's proposals as `item.v1.json` and the space they are for. Members go by name only: the
 * server gives each a handle by its place in [members] (`m1`, the user, first), and each proposal one by its place in
 * [proposals] (`p1` first).
 */
@Serializable
internal data class AdjustRequestData(
    val text: String,
    val language: String,
    val today: String,
    val newSpace: Boolean,
    val space: String,
    val members: List<InterviewMemberDocument>,
    val items: List<String>,
    val proposals: List<ItemProposalDocument>,
    val conversation: List<ChatLineDocument>,
)

/** One entry of `adjustment.v1.json`: the proposal it keeps or changes (`p1`), if any, and the item it is now. */
@Serializable
internal data class AdjustedEntryDocument(val from: String? = null, val item: JsonElement)
