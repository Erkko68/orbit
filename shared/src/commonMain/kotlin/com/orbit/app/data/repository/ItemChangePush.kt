package com.orbit.app.data.repository

import com.orbit.app.domain.repository.AuthRepository
import io.ktor.client.HttpClient
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.content.TextContent
import io.ktor.http.isSuccess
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
