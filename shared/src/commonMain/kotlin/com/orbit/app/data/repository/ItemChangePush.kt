package com.orbit.app.data.repository

import co.touchlab.kermit.Logger
import com.orbit.app.domain.repository.AuthRepository
import io.ktor.client.HttpClient
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.content.TextContent
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * Tells the assistant server that an item changed, as the signed-in user: it pushes the change to the other members'
 * phones through the space's FCM topic (ADR 0019). Throws when the server cannot be reached or refuses.
 */
class ItemChangePush(
    private val client: HttpClient,
    private val auth: AuthRepository,
    private val baseUrl: String = ASSISTANT_SERVER_URL,
) {
    /** Lives as long as the app: this is a singleton, and a push outlives the screen that wrote. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /**
     * [writeLocally], then the push of each of [itemIds] to the other members once Firestore has the write, even after
     * the caller stopped waiting. A write the server refuses pushes nothing. A push that fails is only logged: the
     * other phones catch up when they next open the app.
     */
    suspend fun writePushed(
        what: String,
        spaceId: String,
        itemIds: List<String>,
        completed: Boolean = false,
        write: suspend () -> Unit,
    ) {
        val committed = scope.async { write() }
        scope.launch {
            if (runCatching { committed.await() }.isFailure) return@launch
            itemIds.forEach { itemId ->
                try {
                    send(spaceId, itemId, completed)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Logger.w(e) { "Could not push the change of item $itemId" }
                }
            }
        }
        writeLocally(what) { committed.await() }
    }

    suspend fun send(spaceId: String, itemId: String, completed: Boolean) {
        val body = buildJsonObject {
            putJsonObject("data") {
                put("spaceId", spaceId)
                put("itemId", itemId)
                put("event", if (completed) "completed" else "changed")
            }
        }
        val response = client.post("${baseUrl.trimEnd('/')}/changes") {
            bearerAuth(auth.idToken())
            setBody(TextContent(body.toString(), ContentType.Application.Json))
        }
        check(response.status.isSuccess()) { "The server refused the change of $itemId: ${response.bodyAsText()}" }
    }
}
