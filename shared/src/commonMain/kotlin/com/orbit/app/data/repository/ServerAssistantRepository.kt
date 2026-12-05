package com.orbit.app.data.repository

import androidx.compose.ui.text.intl.Locale
import com.orbit.app.core.membersOrYou
import com.orbit.app.data.mapper.InterviewContext
import com.orbit.app.data.mapper.interviewRequest
import com.orbit.app.data.mapper.interviewStep
import com.orbit.app.data.mapper.quickAddItems
import com.orbit.app.data.mapper.quickAddRequest
import com.orbit.app.domain.model.AssistantError
import com.orbit.app.domain.model.AssistantException
import com.orbit.app.domain.model.InterviewAnswer
import com.orbit.app.domain.model.InterviewStep
import com.orbit.app.domain.model.Member
import com.orbit.app.domain.model.NewItem
import com.orbit.app.domain.model.deletableBy
import com.orbit.app.domain.repository.AssistantRepository
import com.orbit.app.domain.repository.AuthRepository
import com.orbit.app.domain.repository.ItemRepository
import com.orbit.app.domain.repository.SpaceRepository
import io.ktor.client.HttpClient
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.content.TextContent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import kotlin.time.Clock

/** Where the assistant server answers (ADR 0007): HTTPS through the Cloudflare tunnel to Èric's server. */
internal const val ASSISTANT_SERVER_URL = "https://orbit.biri.es"

/**
 * Calls `POST /interview` on the assistant server, as the signed-in user, with what the interview is about (#66): the
 * phone's language and day, and the space's name, member names (the user's first, so the server names them m1) and item
 * titles. A new space has only the user. For a removal request (#89) it also sends the items the user may delete, as
 * `firestore.rules` decides, so the assistant never proposes one the user could not. Quick add (#93) calls
 * `POST /quick-add` with the user's line and the same context.
 */
class ServerAssistantRepository(
    private val client: HttpClient,
    private val auth: AuthRepository,
    private val spaces: SpaceRepository,
    private val items: ItemRepository,
    private val baseUrl: String = ASSISTANT_SERVER_URL,
) : AssistantRepository {
    override suspend fun nextStep(spaceId: String, answers: List<InterviewAnswer>): InterviewStep {
        val token = auth.idToken()
        val me = orNetworkError { auth.session.first()?.id }
        val members = membersUserFirst(spaceId, me)
        val all = if (spaceId.isEmpty()) emptyList() else orNetworkError { items.observeItems(spaceId).first() }
        val removable = all.filter { it.deletableBy(me, members) }
        val space = if (spaceId.isEmpty()) null else orNetworkError { spaces.observeSpaces().first().find { it.id == spaceId } }
        val context = InterviewContext(
            language = Locale.current.language,
            today = Clock.System.todayIn(TimeZone.currentSystemDefault()),
            newSpace = spaceId.isEmpty(),
            spaceName = space?.name.orEmpty(),
            memberNames = members.map { it.displayName },
            itemTitles = all.map { it.title },
            removable = removable,
        )
        val body = orNetworkError {
            client.post("${baseUrl.trimEnd('/')}/interview") {
                bearerAuth(token)
                setBody(TextContent(interviewRequest(answers, context), ContentType.Application.Json))
            }.bodyAsText()
        }
        // The server named the members m1, m2… and the removable items i1, i2… in these orders.
        return interviewStep(body, members = members.map { it.userId }, removable = removable)
    }

    override suspend fun quickAdd(spaceId: String, text: String): List<NewItem> {
        val token = auth.idToken()
        val members = membersUserFirst(spaceId, orNetworkError { auth.session.first()?.id })
        val all = orNetworkError { items.observeItems(spaceId).first() }
        val space = orNetworkError { spaces.observeSpaces().first().find { it.id == spaceId } }
        val context = InterviewContext(
            language = Locale.current.language,
            today = Clock.System.todayIn(TimeZone.currentSystemDefault()),
            newSpace = false,
            spaceName = space?.name.orEmpty(),
            memberNames = members.map { it.displayName },
            itemTitles = all.map { it.title },
        )
        val body = orNetworkError {
            client.post("${baseUrl.trimEnd('/')}/quick-add") {
                bearerAuth(token)
                setBody(TextContent(quickAddRequest(text, context), ContentType.Application.Json))
            }.bodyAsText()
        }
        return quickAddItems(body, members = members.map { it.userId })
    }

    /** Stable: the others keep their order. The proposals' handles (m1, m2…) map back through this same list. */
    private suspend fun membersUserFirst(spaceId: String, me: String?): List<Member> =
        orNetworkError { spaces.membersOrYou(spaceId, auth).first() }.sortedByDescending { it.userId == me }

    /** What the call needs from Firestore or the network: a failure means the assistant cannot be reached. */
    private suspend fun <T> orNetworkError(read: suspend () -> T): T = try {
        read()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        throw AssistantException(AssistantError.NETWORK, e)
    }
}
