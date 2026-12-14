package com.orbit.app.data.repository

import com.orbit.app.data.mapper.ChecklistDocument
import com.orbit.app.data.mapper.CostDocument
import com.orbit.app.data.mapper.EffortDocument
import com.orbit.app.data.mapper.EntryDocument
import com.orbit.app.data.mapper.ExpenseDocument
import com.orbit.app.data.mapper.ItemDocument
import com.orbit.app.data.mapper.ModulesDocument
import com.orbit.app.data.mapper.RecurrenceDocument
import com.orbit.app.data.mapper.ReminderDocument
import com.orbit.app.data.mapper.STATUS_OPEN
import com.orbit.app.data.mapper.ScheduleDocument
import com.orbit.app.data.mapper.AssignmentDocument
import com.orbit.app.data.mapper.asGivenBy
import com.orbit.app.data.mapper.assignmentOf
import com.orbit.app.data.mapper.moduleKey
import com.orbit.app.domain.model.ActivityAction
import com.orbit.app.domain.model.Assignment
import com.orbit.app.domain.model.ModuleType
import dev.gitlive.firebase.firestore.Timestamp
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.builtins.serializer

/*
 * The pure half of undo (#84): what an entry of the history kept, as the fields to put back. The Firestore half is
 * `FirestoreUndoRepository`. An entry keeps each previous value as JSON text under the stored path of its field, so
 * putting it back needs the serializer of that path: this table is the mirror of the `previous<T>` calls that write
 * the entries, and a path it does not know (a field of a newer build) is refused instead of guessed.
 */

/** One field to put back: [value] is the previous value, or null for a field that was not there, which is removed. */
internal class RestoredField(val path: String, val serializer: KSerializer<Any>, val value: Any?)

@Suppress("UNCHECKED_CAST")
private fun <T : Any> KSerializer<T>.erased(): KSerializer<Any> = this as KSerializer<Any>

private val scalars: Map<String, KSerializer<Any>> = buildMap {
    listOf("title", "description", "details", STATUS, "createdBy", COMPLETED_BY, COST_EXPENSE_ID, "paidBy", "date", "kind", "itemId")
        .forEach { put(it, String.serializer().erased()) }
    put(EFFORT_RECORDED, Boolean.serializer().erased())
    put("split", MapSerializer(String.serializer(), Long.serializer()).erased())
    put(CUSTOM_ALLOCATION, MapSerializer(String.serializer(), Boolean.serializer()).erased())
}

private val modules: Map<String, KSerializer<Any>> = mapOf(
    moduleKey(ModuleType.SCHEDULE) to ScheduleDocument.serializer().erased(),
    moduleKey(ModuleType.RECURRENCE) to RecurrenceDocument.serializer().erased(),
    moduleKey(ModuleType.ASSIGNMENT) to AssignmentDocument.serializer().erased(),
    moduleKey(ModuleType.CHECKLIST) to ChecklistDocument.serializer().erased(),
    moduleKey(ModuleType.REMINDER) to ReminderDocument.serializer().erased(),
    moduleKey(ModuleType.COST) to CostDocument.serializer().erased(),
    moduleKey(ModuleType.EFFORT) to EffortDocument.serializer().erased(),
)

private val entryFields: Map<String, KSerializer<Any>> = mapOf(
    "checked" to Boolean.serializer().erased(),
    "text" to String.serializer().erased(),
    "quantity" to Int.serializer().erased(),
)

/** The serializer of the field stored at [path], or null when this build does not know that field. */
internal fun restorableSerializer(path: String): KSerializer<Any>? {
    scalars[path]?.let { return it }
    val parts = path.split('.')
    if (parts.first() != MODULES) return null
    val checklist = moduleKey(ModuleType.CHECKLIST)
    return when {
        parts.size == 2 -> modules[parts[1]]
        parts.size == 3 && parts[1] == moduleKey(ModuleType.ASSIGNMENT) && parts[2] == "assigneeIds" ->
            ListSerializer(String.serializer()).erased()

        parts.size == 4 && parts[1] == checklist && parts[2] == "entries" -> EntryDocument.serializer().erased()
        parts.size == 5 && parts[1] == checklist && parts[2] == "entries" -> entryFields[parts[4]]
        else -> null
    }
}

/** Every path of [changes] with its previous value decoded. Throws when one is not a field this build knows. */
internal fun restoredFields(changes: Map<String, String>): List<RestoredField> = changes.map { (path, json) ->
    val serializer = checkNotNull(restorableSerializer(path)) { "Cannot put back $path: this build does not know it" }
    RestoredField(path, serializer, activityJson.decodeFromString(serializer.nullable, json))
}

private fun <T : Any> Map<String, String>.read(path: String, serializer: KSerializer<T>): T? =
    this[path]?.let { activityJson.decodeFromString(serializer.nullable, it) }

/** Responsibility restored by an undo, decoded from the same history fields the write restores. */
internal fun undoAssignmentPushChange(
    itemId: String,
    before: Assignment?,
    action: ActivityAction,
    changes: Map<String, String>,
): ItemPushChange {
    val after = when (action) {
        ActivityAction.DELETE -> changes.read(MODULES, ModulesDocument.serializer())?.assignment?.let(::assignmentOf)
        ActivityAction.EDIT -> changes.read("$MODULES.assignment", AssignmentDocument.serializer())?.let(::assignmentOf)
        else -> null
    }
    return assignmentPushChange(itemId, before, after)
}

/**
 * The item a delete took away, made again by [userId]: open and theirs, because that is all the rules let anyone
 * create. The title and the modules come from [removed] (what the delete kept), and `details` is the old name of the
 * description.
 */
internal fun recreatedItem(spaceId: String, userId: String, removed: Map<String, String>) = ItemDocument(
    spaceId = spaceId,
    title = removed.read("title", String.serializer()) ?: error("The deleted item kept no title"),
    // Items from before the one description (ADR 0010) have both; the app shows them together, so they come back so.
    description = listOfNotNull(removed.read("description", String.serializer()), removed.read("details", String.serializer()))
        .filter { it.isNotBlank() }.joinToString("\n\n").ifEmpty { null },
    status = STATUS_OPEN,
    createdBy = userId,
    createdAt = Timestamp.ServerTimestamp,
    modules = (removed.read(MODULES, ModulesDocument.serializer()) ?: ModulesDocument()).asGivenBy(userId),
)

/** The expense a delete took away, made again by [userId], who becomes its creator as the rules require. */
internal fun recreatedExpense(spaceId: String, userId: String, removed: Map<String, String>) = ExpenseDocument(
    spaceId = spaceId,
    title = removed.read("title", String.serializer()) ?: error("The deleted expense kept no title"),
    paidBy = removed.read("paidBy", String.serializer()) ?: error("The deleted expense kept no payer"),
    split = removed.read("split", MapSerializer(String.serializer(), Long.serializer()))
        ?: error("The deleted expense kept no split"),
    date = removed.read("date", String.serializer()) ?: error("The deleted expense kept no date"),
    createdBy = userId,
    createdAt = Timestamp.ServerTimestamp,
    kind = removed.read("kind", String.serializer()) ?: "expense",
    itemId = removed.read("itemId", String.serializer()),
    customAllocation = removed.read(CUSTOM_ALLOCATION, MapSerializer(String.serializer(), Boolean.serializer())),
)
