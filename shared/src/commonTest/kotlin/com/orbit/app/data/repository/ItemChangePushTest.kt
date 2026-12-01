package com.orbit.app.data.repository

import com.orbit.app.testing.InMemoryAuthRepository
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ItemChangePushTest {
    private val requests = mutableListOf<HttpRequestData>()
    private val auth = InMemoryAuthRepository()

    private fun push(status: HttpStatusCode = HttpStatusCode.OK) = ItemChangePush(
        HttpClient(
            MockEngine { request ->
                requests += request
                respond("{}", status)
            },
        ),
        auth,
        "https://assistant.test/",
    )

    @Test
    fun postsTheChangeAsTheSignedInUser() = runTest {
        auth.signIn("ana@orbit.app", "secret")

        push().send("space-1", "item-1", completed = true)

        val request = requests.single()
        assertEquals("https://assistant.test/changes", request.url.toString())
        assertEquals("Bearer token-ana@orbit.app", request.headers[HttpHeaders.Authorization])
        assertEquals(
            """{"data":{"spaceId":"space-1","itemId":"item-1","event":"completed"}}""",
            (request.body as TextContent).text,
        )
    }

    @Test
    fun anyOtherChangeIsSentAsChanged() = runTest {
        auth.signIn("ana@orbit.app", "secret")

        push().send("space-1", "item-1", completed = false)

        assertEquals(
            """{"data":{"spaceId":"space-1","itemId":"item-1","event":"changed"}}""",
            (requests.single().body as TextContent).text,
        )
    }

    @Test
    fun aRefusalThrows() = runTest {
        auth.signIn("ana@orbit.app", "secret")

        assertFailsWith<IllegalStateException> {
            push(HttpStatusCode.Forbidden).send("space-1", "item-1", completed = false)
        }
    }
}
