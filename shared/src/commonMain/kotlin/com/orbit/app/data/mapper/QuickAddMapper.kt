package com.orbit.app.data.mapper

import com.orbit.app.domain.model.AssistantError
import com.orbit.app.domain.model.AssistantException
import com.orbit.app.domain.model.NewItem
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

private val json = Json { ignoreUnknownKeys = true }

/** The body of `POST /quick-add` for the user's [text] (#93), about the space in [context]. */
internal fun quickAddRequest(text: String, context: InterviewContext): String = json.encodeToString(
    QuickAddRequest.serializer(),
    QuickAddRequest(
        QuickAddRequestData(
            text = text,
            language = context.language,
            today = context.today.toString(),
            space = context.spaceName,
            members = context.memberNames.mapIndexed { index, name -> InterviewMemberDocument(name.ifBlank { "Member ${index + 1}" }) },
            items = context.itemTitles,
        ),
    ),
)

/**
 * The items in the server's reply, or the [AssistantException] it stands for. A reply that is not the callable shape
 * means the server is not answering. [members] are the uids the request names, in the order of their handles (`m1`,
 * the user, first).
 */
internal fun quickAddItems(body: String, members: List<String>): List<NewItem> {
    val reply = try {
        json.decodeFromString(QuickAddReply.serializer(), body)
    } catch (e: SerializationException) {
        throw AssistantException(AssistantError.UNAVAILABLE, e)
    } catch (e: IllegalArgumentException) {
        throw AssistantException(AssistantError.UNAVAILABLE, e)
    }
    reply.error?.let { throw refusal(it) }
    return quickAddOf(reply.result ?: throw AssistantException(AssistantError.UNAVAILABLE), members)
}
