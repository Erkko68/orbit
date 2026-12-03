package com.orbit.app.data.mapper

import com.orbit.app.domain.repository.ExportCategory
import kotlinx.serialization.json.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PersonalDataExportTest {
    private fun record(id: String, author: String, field: String = "createdBy") = buildJsonObject {
        put("id", id)
        put(field, author)
        put("title", "Spesa \"caffè\"\n☕")
        put("spaceId", "flat")
        put("currency", "JPY")
        put("split", buildJsonObject { put("bea", 9_007_199_254_740_993L) })
    }

    private val source
        get() = ExportSource(
            userId = "ana", exportedAt = "2026-12-03T10:00:00Z",
            profile = buildJsonObject {
                put("email", JsonNull); put("language", "it"); put(
                "aiConsentAt",
                "2026-11-01T10:00:00Z"
            )
            },
            memberships = listOf(buildJsonObject {
                put("id", "ana"); put(
                "joinedAt",
                "2026-01-01T10:00:00Z"
            ); put("role", "admin")
            }),
            items = listOf(record("mine", "ana"), record("other", "bea")),
            completions = (1..15).map { record("completion-$it", "ana", "completedBy") } + record(
                "other",
                "bea",
                "completedBy"
            ),
            expenses = listOf(record("mine", "ana"), record("paid-by-me-but-created-by-bea", "bea")),
        )

    @Test
    fun fullExportKeepsMetadataOwnRecordsAndEveryCompletion() {
        val json = Json.parseToJsonElement(personalDataJson(source, ExportCategory.entries.toSet())).jsonObject
        assertEquals(1, json.getValue("schemaVersion").jsonPrimitive.int)
        assertEquals(source.profile, json["profile"])
        assertEquals(JsonArray(source.memberships), json["memberships"])
        assertEquals(15, json.getValue("completions").jsonArray.size)
        assertEquals(
            listOf("mine"),
            json.getValue("items").jsonArray.map { it.jsonObject.getValue("id").jsonPrimitive.content })
        val expense = json.getValue("expenses").jsonArray.single().jsonObject
        assertEquals(9_007_199_254_740_993L, expense.getValue("split").jsonObject.getValue("bea").jsonPrimitive.long)
        assertEquals("Spesa \"caffè\"\n☕", expense.getValue("title").jsonPrimitive.content)
        assertTrue(json.getValue("scope").jsonPrimitive.content.contains("inaccessible"))
    }

    @Test
    fun eachSingleCategoryExcludesAllUnselectedContent() {
        val names = listOf("profile", "memberships", "items", "completions", "expenses")
        ExportCategory.entries.forEachIndexed { index, category ->
            val json = Json.parseToJsonElement(personalDataJson(source, setOf(category))).jsonObject
            names.forEachIndexed { other, name -> assertEquals(index == other, name in json) }
        }
    }

    @Test
    fun combinationsAndEmptyListsRemainUnambiguous() {
        val json = Json.parseToJsonElement(
            personalDataJson(
                ExportSource("ana", "now"),
                setOf(ExportCategory.ITEMS, ExportCategory.EXPENSES)
            )
        ).jsonObject
        assertEquals(JsonArray(emptyList()), json["items"])
        assertEquals(JsonArray(emptyList()), json["expenses"])
        assertFalse("profile" in json)
        assertFailsWith<IllegalArgumentException> { personalDataJson(source, emptySet()) }
        assertFailsWith<IllegalStateException> {
            personalDataJson(
                ExportSource("ana", "now"),
                setOf(ExportCategory.PROFILE)
            )
        }
    }

    @Test
    fun includesExpensesCreatedPaidOrSharedWithUserIncludingZeroSharesAndSettlements() {
        fun expense(
            id: String,
            creator: String = "bea",
            payer: String = "bea",
            split: JsonObject = buildJsonObject { put("bea", 100) },
            allocation: JsonObject? = null
        ) = buildJsonObject {
            put("id", id)
            put("createdBy", creator)
            put("paidBy", payer)
            put("split", split)
            put("kind", "settlement")
            allocation?.let { put("customAllocation", it) }
        }

        val expenses = listOf(
            expense("created", creator = "ana"),
            expense("paid", payer = "ana"),
            expense("split", split = buildJsonObject { put("ana", 50); put("bea", 50) }),
            expense("zero", split = buildJsonObject { put("ana", 0); put("bea", 100) }),
            expense("selected-zero", allocation = buildJsonObject { put("ana", false); put("bea", true) }),
            expense("unrelated"),
        )
        val json = Json.parseToJsonElement(
            personalDataJson(
                source.copy(expenses = expenses),
                setOf(ExportCategory.EXPENSES)
            )
        ).jsonObject
        assertEquals(
            listOf("created", "paid", "split", "zero", "selected-zero"),
            json.getValue("expenses").jsonArray.map { it.jsonObject.getValue("id").jsonPrimitive.content })
    }
}
