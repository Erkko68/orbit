package com.orbit.app.data.repository

import androidx.compose.ui.text.intl.Locale
import com.orbit.app.core.membersOrYou
import com.orbit.app.core.today
import com.orbit.app.data.mapper.InterviewContext
import com.orbit.app.data.mapper.adjustRequest
import com.orbit.app.data.mapper.adjustedPlan
import com.orbit.app.data.mapper.interviewRequest
import com.orbit.app.data.mapper.interviewStep
import com.orbit.app.data.mapper.quickAddItems
import com.orbit.app.data.mapper.quickAddRequest
import com.orbit.app.domain.model.AdjustedPlan
import com.orbit.app.domain.model.AssistantError
import com.orbit.app.domain.model.AssistantException
import com.orbit.app.domain.model.ChatLine
import com.orbit.app.domain.model.InterviewAnswer
import com.orbit.app.domain.model.InterviewStep
import com.orbit.app.domain.model.Item
import com.orbit.app.domain.model.Member
import com.orbit.app.domain.model.NewItem
import com.orbit.app.domain.model.Proposal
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

/** Where the assistant server answers (ADR 0007): HTTPS through the Cloudflare tunnel to Èric's server. */
internal const val ASSISTANT_SERVER_URL = "https://orbit.biri.es"

/**
 * Calls `POST /interview` on the assistant server, as the signed-in user, with what the interview is about (#66): the
 * phone's language and day, and the space's name, member names (the user's first, so the server names them m1) and item
 * titles. A new space has only the user. For a removal request (#89) it also sends the items the user may delete, as
 * `firestore.rules` decides, so the assistant never proposes one the user could not. Quick add (#93) calls
 * `POST /quick-add` with the user's line and the same context, and a plan adjustment (#88) `POST /adjust-plan` with the
 * user's request and the plan's proposals.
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
        val context = contextOf(spaceId, members, all, removable)
        val body = post("interview", token, interviewRequest(answers, context))
        // The server named the members m1, m2… and the removable items i1, i2… in these orders.
        return interviewStep(body, members = members.map { it.userId }, removable = removable)
    }

    override suspend fun quickAdd(spaceId: String, text: String, conversation: List<ChatLine>): List<NewItem> {
        val token = auth.idToken()
        val members = membersUserFirst(spaceId, orNetworkError { auth.session.first()?.id })
        val all = orNetworkError { items.observeItems(spaceId).first() }
        val body = post("quick-add", token, quickAddRequest(text, contextOf(spaceId, members, all), conversation))
        return quickAddItems(body, members = members.map { it.userId })
    }

    override suspend fun adjustPlan(
        spaceId: String,
        proposals: List<Proposal>,
        text: String,
        conversation: List<ChatLine>,
    ): AdjustedPlan {
        val token = auth.idToken()
        val members = membersUserFirst(spaceId, orNetworkError { auth.session.first()?.id })
        val all = if (spaceId.isEmpty()) emptyList() else orNetworkError { items.observeItems(spaceId).first() }
        val uids = members.map { it.userId }
        val request = adjustRequest(text, proposals, contextOf(spaceId, members, all), uids, conversation)
        val body = post("adjust-plan", token, request)
        return adjustedPlan(body, members = uids, sent = proposals)
    }

    /** What every request says about the space: a new one has no id, so no name. */
    private suspend fun contextOf(
        spaceId: String,
        members: List<Member>,
        all: List<Item>,
        removable: List<Item> = emptyList(),
    ): InterviewContext {
        val space = if (spaceId.isEmpty()) null else orNetworkError { spaces.observeSpaces().first().find { it.id == spaceId } }
        return InterviewContext(
            language = Locale.current.language,
            today = today(),
            newSpace = spaceId.isEmpty(),
            spaceName = space?.name.orEmpty(),
            memberNames = members.map { it.displayName },
            itemTitles = all.map { it.title },
            removable = removable,
        )
    }

    /** The server's reply to [json] sent to [path] as the user with [token]. */
    private suspend fun post(path: String, token: String, json: String): String = orNetworkError {
        client.post("${baseUrl.trimEnd('/')}/$path") {
            bearerAuth(token)
            setBody(TextContent(json, ContentType.Application.Json))
        }.bodyAsText()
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
