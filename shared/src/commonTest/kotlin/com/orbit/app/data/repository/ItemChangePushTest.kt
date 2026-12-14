package com.orbit.app.data.repository

import com.orbit.app.testing.InMemoryAuthRepository
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpRequestPipeline
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlin.test.Test
import kotlin.test.AfterTest
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ItemChangePushTest {
    private val requests = mutableListOf<HttpRequestData>()
    private var requestStarts = 0
    private val auth = InMemoryAuthRepository()
    private var writeScope: CoroutineScope? = null

    @AfterTest
    fun cancelTheWriteScope() {
        writeScope?.cancel()
    }

    private fun client(status: HttpStatusCode = HttpStatusCode.OK) = HttpClient(
        MockEngine { request ->
            requests += request
            respond("{}", status)
        },
    ).apply {
        // Observe request start before any mock-engine dispatcher switch.
        requestPipeline.intercept(HttpRequestPipeline.Before) {
            requestStarts++
            proceed()
        }
    }

    private fun push(status: HttpStatusCode = HttpStatusCode.OK) =
        ItemChangePush(client(status), auth, "https://assistant.test/")

    private fun TestScope.scopedPush(status: HttpStatusCode = HttpStatusCode.OK): ItemChangePush {
        // Match the app's SupervisorJob: a rejected deferred write is observed by its caller, not an uncaught test error.
        val scope = CoroutineScope(backgroundScope.coroutineContext + SupervisorJob())
        writeScope = scope
        return ItemChangePush(client(status), auth, "https://assistant.test/", scope)
    }

    private suspend fun TestScope.awaitPushes() {
        writeScope!!.coroutineContext[Job]!!.children.toList().joinAll()
    }

    @Test
    fun postsTheChangeAsTheSignedInUser() = runTest {
        auth.signIn("ana@orbit.app", "secret")

        push().send("space-1", ItemPushChange("item-1", completed = true))

        val request = requests.single()
        assertEquals("https://assistant.test/changes", request.url.toString())
        assertEquals("Bearer token-ana@orbit.app", request.headers[HttpHeaders.Authorization])
        assertEquals(
            """{"data":{"spaceId":"space-1","itemId":"item-1","event":"completed"}}""",
            withoutChangeId(request),
        )
    }

    @Test
    fun anyOtherChangeIsSentAsChanged() = runTest {
        auth.signIn("ana@orbit.app", "secret")

        push().send("space-1", ItemPushChange("item-1"))

        assertEquals(
            """{"data":{"spaceId":"space-1","itemId":"item-1","event":"changed"}}""",
            withoutChangeId(requests.single()),
        )
    }

    @Test
    fun aRefusalThrows() = runTest {
        auth.signIn("ana@orbit.app", "secret")

        assertFailsWith<IllegalStateException> {
            push(HttpStatusCode.Forbidden).send("space-1", ItemPushChange("item-1"))
        }
    }

    @Test
    fun sendsTheNewTurnWithTheCompletionInOneRequest() = runTest {
        auth.signIn("ana@orbit.app", "secret")
        push().send("space1", ItemPushChange("item1", true, setOf("ben"), true))
        val data =
            Json.parseToJsonElement((requests.single().body as TextContent).text).jsonObject.getValue("data").jsonObject
        assertEquals("completed", data.getValue("event").jsonPrimitive.content)
        assertEquals("[\"ben\"]", data.getValue("assignedIds").toString())
        assertEquals("true", data.getValue("turn").toString())
        assertNotNull(data["changeId"])
    }

    @Test
    fun sendsWhoAssignedTheItemWhenItsAssigneeDeclines() = runTest {
        auth.signIn("ana@orbit.app", "secret")
        push().send("space1", ItemPushChange("item1", declinedTo = "ben"))
        val data =
            Json.parseToJsonElement((requests.single().body as TextContent).text).jsonObject.getValue("data").jsonObject
        assertEquals("changed", data.getValue("event").jsonPrimitive.content)
        assertEquals("ben", data.getValue("declinedTo").jsonPrimitive.content)
        assertNotNull(data["changeId"])
    }

    @Test
    fun sendsNoDeclinedToUnlessSomeoneDeclined() = runTest {
        auth.signIn("ana@orbit.app", "secret")
        push().send("space1", ItemPushChange("item1"))
        val data =
            Json.parseToJsonElement((requests.single().body as TextContent).text).jsonObject.getValue("data").jsonObject
        assertEquals(null, data["declinedTo"])
    }

    @Test
    fun waitsForTheCommitThenPushesEachItemOnlyOnce() = runTest {
        auth.signIn("ana@orbit.app", "secret")
        val confirmed = CompletableDeferred<Unit>()
        val writer = scopedPush()
        val saving = backgroundScope.launch {
            writer.writePushed(
                "Batch",
                "space1",
                listOf(ItemPushChange("item1"), ItemPushChange("item1"), ItemPushChange("item2"))
            ) {
                confirmed.await()
            }
        }
        runCurrent()
        assertEquals(0, requestStarts)
        assertTrue(requests.isEmpty())
        confirmed.complete(Unit)
        saving.join()
        awaitPushes()
        val ids = requests.map {
            Json.parseToJsonElement((it.body as TextContent).text).jsonObject.getValue("data").jsonObject.getValue("itemId").jsonPrimitive.content
        }
        assertEquals(listOf("item1", "item2"), ids)
    }

    @Test
    fun aRefusedWriteNeverPushes() = runTest {
        auth.signIn("ana@orbit.app", "secret")
        assertFailsWith<IllegalStateException> {
            scopedPush().writePushed(
                "Denied",
                "space1",
                listOf(ItemPushChange("item1"))
            ) { error("Rules refused the write") }
        }
        awaitPushes()
        assertEquals(0, requestStarts)
        assertTrue(requests.isEmpty())
    }

    @Test
    fun aFailedPushDoesNotUndoOrFailAnAcceptedWrite() = runTest {
        auth.signIn("ana@orbit.app", "secret")
        var saved = false
        scopedPush(HttpStatusCode.Forbidden).writePushed("Saved", "space1", listOf(ItemPushChange("item1"))) {
            saved = true
        }
        awaitPushes()
        assertTrue(saved)
        assertEquals(1, requests.size)
    }

    private fun withoutChangeId(request: HttpRequestData): String {
        val data = Json.parseToJsonElement((request.body as TextContent).text).jsonObject.getValue("data").jsonObject
        assertNotNull(data["changeId"])
        return "{\"data\":" + kotlinx.serialization.json.JsonObject(data - "changeId") + "}"
    }
}
