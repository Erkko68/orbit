package com.orbit.app.data.mapper

import com.orbit.app.domain.model.AdjustedProposal
import com.orbit.app.domain.model.Assignment
import com.orbit.app.domain.model.AssistantError
import com.orbit.app.domain.model.AssistantException
import com.orbit.app.domain.model.ChatLine
import com.orbit.app.domain.model.Checklist
import com.orbit.app.domain.model.ChecklistEntry
import com.orbit.app.domain.model.Cost
import com.orbit.app.domain.model.Effort
import com.orbit.app.domain.model.ItemModules
import com.orbit.app.domain.model.NewItem
import com.orbit.app.domain.model.Proposal
import com.orbit.app.domain.model.Recurrence
import com.orbit.app.domain.model.Reminder
import com.orbit.app.domain.model.Schedule
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.minutes

class AdjustMapperTest {
    private val members = listOf("uid-ana", "uid-biel", "uid-carla")
    private val context = InterviewContext(
        language = "en",
        today = LocalDate(2026, 12, 10),
        newSpace = false,
        spaceName = "Flat",
        memberNames = listOf("Ana", "Biel", "Carla"),
        itemTitles = listOf("Groceries"),
    )

    // Edited by the user in the item form: its entries have the form's ids, and it costs something.
    private val bins = Proposal(
        "proposal-0",
        NewItem(
            "Bins",
            modules = ItemModules(
                schedule = Schedule(LocalDate(2026, 12, 14), time = LocalTime(20, 0), duration = 5.minutes),
                recurrence = Recurrence.Weeks(1, setOf(DayOfWeek.THURSDAY, DayOfWeek.MONDAY)),
                assignment = Assignment.Rotation(listOf("uid-ana", "uid-biel", "uid-carla"), current = "uid-biel"),
                checklist = Checklist(listOf(ChecklistEntry("form-id", "Glass", quantity = 2, order = 0))),
                reminder = Reminder(listOf(60.minutes)),
                cost = Cost("uid-ana", mapOf("uid-ana" to 500L)),
                effort = Effort(10),
            ),
        ),
    )
    private val groceries = Proposal("proposal-1", NewItem("Groceries", "For the week"))

    private fun reply(vararg entries: String) = """{"result":{"version":1,"items":[${entries.joinToString(",")}]}}"""

    private fun adjusted(vararg entries: String) = adjustedPlan(reply(*entries), members, listOf(bins, groceries)).proposals

    @Test
    fun sendsTheProposalsAsTheSchemaHasThemWithMembersAsHandles() {
        val data = Json.parseToJsonElement(adjustRequest("Biel is away", listOf(bins, groceries), context, members, listOf(ChatLine(true, "The bins"))))
            .jsonObject.getValue("data").jsonObject

        assertEquals("\"Biel is away\"", data.getValue("text").toString())
        assertEquals("""[{"mine":true,"text":"The bins"}]""", data.getValue("conversation").toString())
        val proposals = data.getValue("proposals").jsonArray
        assertEquals(
            """{"title":"Bins","modules":{"schedule":{"date":"2026-12-14","time":"20:00","durationMinutes":5},""" +
                """"recurrence":{"unit":"week","every":1,"weekdays":[1,4]},""" +
                """"assignment":{"mode":"rotation","order":["m2","m3","m1"]},""" +
                """"checklist":{"entries":[{"text":"Glass","quantity":2}]},"reminder":{"offsetsMinutes":[60]},""" +
                """"effort":{"minutes":10}}}""",
            proposals[0].toString(),
        )
        assertEquals("""{"title":"Groceries","description":"For the week","modules":{}}""", proposals[1].toString())
    }

    @Test
    fun aProposalKeptAsItWasComesBackAsTheAppHasIt() {
        val proposals = Json.parseToJsonElement(adjustRequest("x", listOf(bins), context, members, emptyList()))
            .jsonObject.getValue("data").jsonObject.getValue("proposals").jsonArray

        val read = adjusted("""{"from":"p1","item":${proposals[0]}}""")

        assertEquals(listOf(AdjustedProposal("proposal-0", bins.item)), read)
    }

    @Test
    fun aChangedProposalKeepsWhatTheSchemaCannotSayAndANewOneIsAdded() {
        val (changed, added) = adjusted(
            """{"from":"p1","item":{"title":"Bins","modules":{"assignment":{"mode":"member","assignees":["m3"]}}}}""",
            """{"item":{"title":"Dinner","modules":{}}}""",
        )

        assertEquals("proposal-0", changed.replaces)
        assertEquals(Assignment.ToMembers(setOf("uid-carla")), changed.item.modules.assignment)
        assertEquals(bins.item.modules.cost, changed.item.modules.cost)
        assertEquals(AdjustedProposal(null, NewItem("Dinner")), added)
    }

    @Test
    fun aChangeTheAppCannotReadKeepsTheProposalAndABadNewItemIsDropped() {
        val read = adjusted(
            """{"from":"p2","item":{"title":" ","modules":{}}}""",
            """{"item":{"title":"Dinner","modules":{"assignment":{"mode":"member","assignees":["m9"]}}}}""",
            """{"from":"p7","item":{"title":"Party","modules":{}}}""",
            """"nonsense"""",
        )

        assertEquals(listOf(AdjustedProposal("proposal-1", groceries.item), AdjustedProposal(null, NewItem("Party"))), read)
    }

    @Test
    fun theReplyComesWithThePlanWhenTheServerWroteOne() {
        fun read(reply: String) = adjustedPlan("""{"result":{"version":1,$reply"items":[]}}""", members, listOf(bins)).reply

        assertEquals("Biel has the bins.", read(""""reply":"Biel has the bins.","""))
        assertNull(read(""))
        assertNull(read(""""reply":" ","""))
    }

    @Test
    fun anotherVersionOrARefusalIsNotUsed() {
        val other = assertFailsWith<AssistantException> {
            adjustedPlan("""{"result":{"version":2,"items":[]}}""", members, listOf(bins))
        }
        val refused = assertFailsWith<AssistantException> {
            adjustedPlan("""{"error":{"status":"RESOURCE_EXHAUSTED"}}""", members, listOf(bins))
        }

        assertEquals(AssistantError.UNAVAILABLE, other.error)
        assertEquals(AssistantError.QUOTA_EXCEEDED, refused.error)
    }
}
