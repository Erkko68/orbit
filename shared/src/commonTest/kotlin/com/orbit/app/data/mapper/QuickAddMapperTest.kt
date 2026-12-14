package com.orbit.app.data.mapper

import com.orbit.app.domain.model.AssistantError
import com.orbit.app.domain.model.AssistantException
import com.orbit.app.domain.model.Checklist
import com.orbit.app.domain.model.ChecklistEntry
import com.orbit.app.domain.model.Cost
import com.orbit.app.domain.model.ItemModules
import com.orbit.app.domain.model.NewItem
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Instant

class QuickAddMapperTest {
    private val members = listOf("uid-ana", "uid-biel")

    private fun reply(vararg proposals: String) = """{"result":{"version":1,"items":[${proposals.joinToString(",")}]}}"""

    private fun items(vararg proposals: String) = quickAddItems(reply(*proposals), members)

    @Test
    fun readsEachItemLikeAPlansProposal() {
        val milk = """{"item":{"title":"Groceries","modules":{"checklist":{"entries":[{"text":"Milk"},{"text":"Eggs"}]}}}}"""

        val read = items(milk)

        val entries = listOf(ChecklistEntry("entry-0", "Milk", order = 0), ChecklistEntry("entry-1", "Eggs", order = 1))
        assertEquals(listOf(NewItem("Groceries", modules = ItemModules(checklist = Checklist(entries)))), read)
    }

    @Test
    fun aCostIsSplitEquallyAndPaidByTheUserUnlessItSaysWho() {
        val rent = """{"item":{"title":"Rent","modules":{}},"cost":{"amountCents":65001}}"""
        val dinner = """{"item":{"title":"Dinner","modules":{}},"cost":{"amountCents":4860,"paidBy":"m2"}}"""

        val (paidByUser, paidByBiel) = items(rent, dinner)

        assertEquals(Cost("uid-ana", mapOf("uid-ana" to 32501L, "uid-biel" to 32500L)), paidByUser.modules.cost)
        assertEquals(Cost("uid-biel", mapOf("uid-ana" to 2430L, "uid-biel" to 2430L)), paidByBiel.modules.cost)
    }

    @Test
    fun dropsWhatBreaksTheRulesAndKeepsTheRest() {
        val ok = """{"item":{"title":"Bins","modules":{}}}"""
        val outsider = """{"item":{"title":"Pay","modules":{}},"cost":{"amountCents":100,"paidBy":"m9"}}"""
        val nothing = """{"item":{"title":"Pay","modules":{}},"cost":{"amountCents":0}}"""
        val blank = """{"item":{"title":" ","modules":{}}}"""
        val notOne = """{"title":"Bins","modules":{}}"""
        val dated = """{"item":{"title":"Dentist","modules":{"schedule":{"date":"2026-13-01"}}}}"""

        assertEquals(listOf(NewItem("Bins")), items(outsider, nothing, ok, blank, notOne, dated))
    }

    @Test
    fun nothingToAddIsNoItems() {
        assertTrue(items().isEmpty())
    }

    @Test
    fun anotherVersionOrNotTheCallableShapeIsUnavailable() {
        for (body in listOf("""{"result":{"version":2,"items":[]}}""", """{"result":{}}""", "{}", "<html>")) {
            val failure = assertFailsWith<AssistantException> { quickAddItems(body, members) }
            assertEquals(AssistantError.UNAVAILABLE, failure.error, body)
        }
    }

    @Test
    fun aRefusalComesBackAsItsErrorWithWhenTheQuotaResets() {
        val body = """{"error":{"status":"RESOURCE_EXHAUSTED","details":{"reason":"quota","resetsAt":"2026-11-18T00:00:00Z"}}}"""

        val failure = assertFailsWith<AssistantException> { quickAddItems(body, members) }

        assertEquals(AssistantError.QUOTA_EXCEEDED, failure.error)
        assertEquals(Instant.parse("2026-11-18T00:00:00Z"), failure.resetsAt)
    }

    @Test
    fun theRequestCarriesTheLineAndNamesOnly() {
        val context = InterviewContext(
            language = "es",
            today = LocalDate(2026, 11, 16),
            newSpace = false,
            spaceName = "Piso",
            memberNames = listOf("Ana", ""),
            itemTitles = listOf("Bins"),
        )

        val data = Json.parseToJsonElement(quickAddRequest("leche", context, emptyList())).jsonObject.getValue("data").jsonObject

        assertEquals("leche", data.getValue("text").jsonPrimitive.content)
        assertEquals("2026-11-16", data.getValue("today").jsonPrimitive.content)
        assertEquals("Piso", data.getValue("space").jsonPrimitive.content)
        assertEquals("""[{"name":"Ana"},{"name":"Member 2"}]""", data.getValue("members").toString())
        assertEquals("""["Bins"]""", data.getValue("items").toString())
    }
}
