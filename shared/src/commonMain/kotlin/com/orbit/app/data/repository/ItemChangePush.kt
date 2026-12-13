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
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import kotlin.uuid.Uuid

/**
 * Tells the assistant server that an item changed, as the signed-in user: it pushes the change to the other members'
 * phones through the space's FCM topic (ADR 0019). Throws when the server cannot be reached or refuses.
 */
class ItemChangePush(
    private val client: HttpClient,
    private val auth: AuthRepository,
    private val baseUrl: String = ASSISTANT_SERVER_URL,
    /** App lifetime by default; tests provide a scope whose queued writes they can await. */
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
) {
    /**
     * [writeLocally], then the push of each of [changes] to the other members once Firestore has the write, even after
     * the caller stopped waiting. A write the server refuses pushes nothing. A push that fails is only logged: the
     * other phones catch up when they next open the app.
     */
    suspend fun writePushed(
        what: String,
        spaceId: String,
        changes: List<ItemPushChange>,
        write: suspend () -> Unit,
    ) {
        val committed = scope.async { write() }
        scope.launch {
            if (runCatching { committed.await() }.isFailure) return@launch
            changes.distinctBy { it.itemId }.forEach { change ->
                try {
                    send(spaceId, change)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Logger.w(e) { "Could not push the change of item ${change.itemId}" }
                }
            }
        }
        writeLocally(what) { committed.await() }
    }

    suspend fun send(spaceId: String, change: ItemPushChange) {
        val body = buildJsonObject {
            putJsonObject("data") {
                put("spaceId", spaceId)
                put("itemId", change.itemId)
                put("event", if (change.completed) "completed" else "changed")
                put("changeId", Uuid.random().toString())
                if (change.assignedIds.isNotEmpty()) {
                    putJsonArray("assignedIds") { change.assignedIds.forEach { add(it) } }
                    put("turn", change.turn)
                }
                change.declinedTo?.let { put("declinedTo", it) }
            }
        }
        val response = client.post("${baseUrl.trimEnd('/')}/changes") {
            bearerAuth(auth.idToken())
            setBody(TextContent(body.toString(), ContentType.Application.Json))
        }
        check(response.status.isSuccess()) { "The server refused the change of ${change.itemId}: ${response.bodyAsText()}" }
    }
}
