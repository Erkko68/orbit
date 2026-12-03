package com.orbit.app.data.mapper

import com.orbit.app.domain.repository.ExportCategory
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** One server read, kept apart from the UI models so stored metadata is not lost. */
internal data class ExportSource(
    val userId: String,
    val exportedAt: String,
    val profile: JsonObject? = null,
    val memberships: List<JsonObject> = emptyList(),
    val items: List<JsonObject> = emptyList(),
    val completions: List<JsonObject> = emptyList(),
    val expenses: List<JsonObject> = emptyList(),
)

private val exportJson = Json { prettyPrint = true }

/** Only selected categories are emitted. Keep a second author check at the serialization boundary. */
internal fun personalDataJson(source: ExportSource, categories: Set<ExportCategory>): String {
    require(categories.isNotEmpty())
    val json = buildJsonObject {
        put("schemaVersion", 1)
        put("exportedAt", source.exportedAt)
        put("userId", source.userId)
        put(
            "scope",
            "Currently accessible spaces only. Former memberships, inaccessible or deleted data are excluded. Reads are not an atomic snapshot."
        )
        if (ExportCategory.PROFILE in categories) put("profile", checkNotNull(source.profile))
        if (ExportCategory.MEMBERSHIPS in categories) put("memberships", JsonArray(source.memberships))
        fun authored(name: String, records: List<JsonObject>, author: String) {
            put(name, JsonArray(records.filter { it[author] == JsonPrimitive(source.userId) }))
        }
        if (ExportCategory.ITEMS in categories) authored("items", source.items, "createdBy")
        if (ExportCategory.COMPLETIONS in categories) authored("completions", source.completions, "completedBy")
        if (ExportCategory.EXPENSES in categories) {
            put("expenses", JsonArray(source.expenses.filter { expense ->
                expense["createdBy"] == JsonPrimitive(source.userId) ||
                        expense["paidBy"] == JsonPrimitive(source.userId) ||
                        (expense["split"] as? JsonObject)?.containsKey(source.userId) == true ||
                        (expense["customAllocation"] as? JsonObject)?.containsKey(source.userId) == true
            }))
        }
    }
    return exportJson.encodeToString(JsonObject.serializer(), json)
}
