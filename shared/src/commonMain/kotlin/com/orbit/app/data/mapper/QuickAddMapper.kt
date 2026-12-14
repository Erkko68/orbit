package com.orbit.app.data.mapper

import com.orbit.app.domain.model.ChatLine
import com.orbit.app.domain.model.NewItem
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.Json

private val json = Json { ignoreUnknownKeys = true }

/** The body of `POST /quick-add` for the user's [text] (#93), about the space in [context], after the [conversation] so far. */
internal fun quickAddRequest(
    text: String,
    context: InterviewContext,
    conversation: List<ChatLine>,
): String = json.encodeToString(
    QuickAddRequest.serializer(),
    QuickAddRequest(
        QuickAddRequestData(
            text = text,
            language = context.language,
            today = context.today.toString(),
            space = context.spaceName,
            members = context.memberNames.mapIndexed { index, name -> InterviewMemberDocument(name.ifBlank { "Member ${index + 1}" }) },
            items = context.itemTitles,
            conversation = conversation.map { ChatLineDocument(it.mine, it.text) },
        ),
    ),
)

/**
 * The items in the server's reply, or the [AssistantException] it stands for. A reply that is not the callable shape
 * means the server is not answering. [members] are the uids the request names, in the order of their handles (`m1`,
 * the user, first).
 */
internal fun quickAddItems(body: String, members: List<String>): List<NewItem> =
    quickAddOf(callableResult(body, JsonObject.serializer()), members)
