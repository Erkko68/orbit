package com.orbit.app.data.mapper

import com.orbit.app.domain.model.AssistantError
import com.orbit.app.domain.model.AssistantException
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

private val json = Json { ignoreUnknownKeys = true }

/** The callable shape every assistant endpoint answers with: a [result], or an [error]. */
@Serializable
internal data class CallableReply<T>(val result: T? = null, val error: ErrorDocument? = null)

/**
 * The result in the server's [body], or the [AssistantException] it stands for. A body that is not the callable shape,
 * such as a proxy's error page, or one without a result, means the server is not answering.
 */
internal fun <T : Any> callableResult(body: String, result: KSerializer<T>): T {
    val reply = try {
        json.decodeFromString(CallableReply.serializer(result), body)
    } catch (e: SerializationException) {
        throw AssistantException(AssistantError.UNAVAILABLE, e)
    } catch (e: IllegalArgumentException) {
        throw AssistantException(AssistantError.UNAVAILABLE, e)
    }
    reply.error?.let { throw refusal(it) }
    return reply.result ?: throw AssistantException(AssistantError.UNAVAILABLE)
}
