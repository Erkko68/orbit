package com.orbit.app.data.repository

import com.orbit.app.data.mapper.AssignmentDocument
import com.orbit.app.data.mapper.EntryDocument
import com.orbit.app.data.mapper.ModulesDocument
import com.orbit.app.data.mapper.STATUS_OPEN
import com.orbit.app.data.mapper.ScheduleDocument
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class UndoFieldsTest {
    private fun <T> encoded(serializer: kotlinx.serialization.KSerializer<T>, value: T) =
        activityJson.encodeToString(serializer, value)

    @Test
    fun knowsTheCoreFieldsOfItemsAndExpenses() {
        listOf("title", "description", "details", "paidBy", "date", "split", "customAllocation", "effortRecorded")
            .forEach { assertNotNull(restorableSerializer(it), it) }
    }

    @Test
    fun knowsEachModuleAndTheChecklistEntriesInsideIt() {
        listOf(
            "modules.schedule", "modules.recurrence", "modules.assignment", "modules.checklist",
            "modules.reminder", "modules.cost", "modules.effort",
            "modules.assignment.assigneeIds",
            "modules.checklist.entries.e1", "modules.checklist.entries.e1.checked",
            "modules.checklist.entries.e1.text", "modules.checklist.entries.e1.quantity",
        ).forEach { assertNotNull(restorableSerializer(it), it) }
    }

    @Test
    fun refusesAPathThisBuildDoesNotKnow() {
        listOf("modules.hologram", "modules.checklist.entries.e1.colour", "modules.schedule.date", "mystery")
            .forEach { assertNull(restorableSerializer(it), it) }
        assertFailsWith<IllegalStateException> { restoredFields(mapOf("title" to "\"A\"", "mystery" to "1")) }
    }

    @Test
    fun decodesThePreviousValueOfEachField() {
        val schedule = encoded(ScheduleDocument.serializer(), ScheduleDocument("2026-12-01", time = "09:30"))
        val fields = restoredFields(
            mapOf(
                "title" to "\"Bins\"",
                "modules.schedule" to schedule,
                "modules.checklist.entries.e1.checked" to "true",
                "modules.assignment.assigneeIds" to "[\"ana\",\"ben\"]",
                "split" to "{\"ana\":500,\"ben\":300}",
            ),
        ).associateBy { it.path }

        assertEquals("Bins", fields.getValue("title").value)
        assertEquals("2026-12-01", (fields.getValue("modules.schedule").value as ScheduleDocument).date)
        assertEquals(true, fields.getValue("modules.checklist.entries.e1.checked").value)
        assertEquals(listOf("ana", "ben"), fields.getValue("modules.assignment.assigneeIds").value)
        assertEquals(mapOf("ana" to 500L, "ben" to 300L), fields.getValue("split").value)
    }

    @Test
    fun aFieldThatWasNotThereComesBackAsNullToBeRemoved() {
        val field = restoredFields(mapOf("modules.reminder" to "null", "description" to "null")).associateBy { it.path }

        assertNull(field.getValue("modules.reminder").value)
        assertNull(field.getValue("description").value)
    }

    @Test
    fun aChecklistEntryComesBackWhole() {
        val json = encoded(EntryDocument.serializer(), EntryDocument("Milk", false, 2, 0))

        val entry = restoredFields(mapOf("modules.checklist.entries.e1" to json)).single().value as EntryDocument

        assertEquals("Milk", entry.text)
        assertEquals(2, entry.quantity)
    }

    @Test
    fun anItemIsMadeAgainOpenAndByWhoUndoesTheDelete() {
        val removed = mapOf(
            "title" to "\"Bins\"",
            "description" to "\"Tuesday night\"",
            "status" to "\"done\"",
            "createdBy" to "\"ben\"",
            "completedBy" to "\"ben\"",
            "effortRecorded" to "true",
            "modules" to encoded(ModulesDocument.serializer(), ModulesDocument(schedule = ScheduleDocument("2026-12-02"))),
        )

        val item = recreatedItem("space-1", "ana", removed)

        assertEquals("Bins", item.title)
        assertEquals("Tuesday night", item.description)
        assertEquals(STATUS_OPEN, item.status)
        assertEquals("ana", item.createdBy)
        assertEquals("space-1", item.spaceId)
        assertEquals("2026-12-02", item.modules.schedule?.date)
    }

    @Test
    fun anItemMadeAgainNamesWhoUndidTheDeleteAsWhoAssignedItAndKeepsNoReplies() {
        val stored = AssignmentDocument(
            "member", listOf("ben", "cy"), assignedBy = "dee", acceptedBy = listOf("ben"), declinedBy = listOf("eve"),
        )
        val removed = mapOf(
            "title" to "\"Bins\"",
            "modules" to encoded(ModulesDocument.serializer(), ModulesDocument(assignment = stored)),
        )

        val assignment = recreatedItem("space-1", "ana", removed).modules.assignment

        assertEquals("ana", assignment?.assignedBy)
        assertEquals(listOf("ben", "cy"), assignment?.assigneeIds)
        assertNull(assignment?.acceptedBy)
        assertNull(assignment?.declinedBy)
    }

    @Test
    fun anItemMadeAgainTakesTheOldNameOfTheDescription() {
        val item = recreatedItem("space-1", "ana", mapOf("title" to "\"Bins\"", "details" to "\"Old text\""))

        assertEquals("Old text", item.description)
        assertNull(item.modules.schedule)
    }

    @Test
    fun anItemWithBothAnOldDetailsAndADescriptionKeepsBoth() {
        val item = recreatedItem(
            "space-1", "ana", mapOf("title" to "\"Bins\"", "description" to "\"New\"", "details" to "\"Old\""),
        )

        assertEquals("New\n\nOld", item.description)
    }

    @Test
    fun aBlankDescriptionIsNotKept() {
        val item = recreatedItem("space-1", "ana", mapOf("title" to "\"Bins\"", "description" to "\"\"", "details" to "\"x\""))

        assertEquals("x", item.description)
        assertNull(recreatedItem("space-1", "ana", mapOf("title" to "\"Bins\"", "description" to "\" \"")).description)
    }

    @Test
    fun anItemThatKeptNoTitleCannotBeMadeAgain() {
        assertFailsWith<IllegalStateException> { recreatedItem("space-1", "ana", mapOf("status" to "\"open\"")) }
    }

    @Test
    fun anExpenseIsMadeAgainByWhoUndoesTheDelete() {
        val removed = mapOf(
            "title" to "\"Dinner\"",
            "paidBy" to "\"ben\"",
            "split" to encoded(MapSerializer(String.serializer(), Long.serializer()), mapOf("ana" to 600L, "ben" to 600L)),
            "date" to "\"2026-11-30\"",
            "createdBy" to "\"ben\"",
            "kind" to "\"expense\"",
            "customAllocation" to encoded(MapSerializer(String.serializer(), Boolean.serializer()), mapOf("ana" to true)),
        )

        val expense = recreatedExpense("space-1", "ana", removed)

        assertEquals("Dinner", expense.title)
        assertEquals("ben", expense.paidBy)
        assertEquals(mapOf("ana" to 600L, "ben" to 600L), expense.split)
        assertEquals("ana", expense.createdBy)
        assertEquals("expense", expense.kind)
        assertNull(expense.itemId)
        assertEquals(mapOf("ana" to true), expense.customAllocation)
    }

    @Test
    fun anExpenseThatKeptNoSplitCannotBeMadeAgain() {
        assertFailsWith<IllegalStateException> {
            recreatedExpense("space-1", "ana", mapOf("title" to "\"Dinner\"", "paidBy" to "\"ben\"", "date" to "\"2026-11-30\""))
        }
    }

    @Test
    fun theListOfAssigneesRoundTrips() {
        val json = encoded(ListSerializer(String.serializer()), listOf("ana"))

        assertEquals(listOf("ana"), restoredFields(mapOf("modules.assignment.assigneeIds" to json)).single().value)
    }
}
