package com.orbit.app.data.repository

import com.orbit.app.domain.model.ActivityAction
import com.orbit.app.domain.model.Assignment
import kotlinx.serialization.SerializationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class UndoAssignmentPushChangeTest {
    @Test
    fun recreatingADeletedItemNotifiesItsRestoredAssignees() {
        val changes = mapOf(MODULES to """{"assignment":{"mode":"member","assigneeIds":["bo"]}}""")
        val notice = undoAssignmentPushChange("dinner", null, ActivityAction.DELETE, changes)
        assertEquals(setOf("bo"), notice.assignedIds)
    }

    @Test
    fun restoringAnAssignmentNotifiesOnlyTheMemberWhoRegainsIt() {
        val changes = mapOf("modules.assignment" to """{"mode":"member","assigneeIds":["ana","bo"]}""")
        val notice =
            undoAssignmentPushChange("dinner", Assignment.ToMembers(setOf("ana")), ActivityAction.EDIT, changes)
        assertEquals(setOf("bo"), notice.assignedIds)
    }

    @Test
    fun restoringARotationNotifiesItsCurrentMemberNotItsWholeOrder() {
        val changes =
            mapOf("modules.assignment" to """{"mode":"rotation","assigneeIds":["bo"],"rotation":["ana","bo"]}""")
        val notice =
            undoAssignmentPushChange("dinner", Assignment.ToMembers(setOf("ana")), ActivityAction.EDIT, changes)
        assertEquals(setOf("bo"), notice.assignedIds)
        assertTrue(notice.turn)
    }

    @Test
    fun removingAnAssignmentOrUndoingAnotherFieldNotifiesNobody() {
        val before = Assignment.ToMembers(setOf("ana"))
        for (changes in listOf(emptyMap(), mapOf("title" to "\"Dinner\""), mapOf("modules.assignment" to "null"))) {
            assertTrue(undoAssignmentPushChange("dinner", before, ActivityAction.EDIT, changes).assignedIds.isEmpty())
        }
        assertTrue(undoAssignmentPushChange("dinner", null, ActivityAction.DELETE, emptyMap()).assignedIds.isEmpty())
        assertTrue(
            undoAssignmentPushChange(
                "dinner",
                null,
                ActivityAction.DELETE,
                mapOf(MODULES to "{}")
            ).assignedIds.isEmpty()
        )
    }

    @Test
    fun undoingACreationDoesNotAssignTheDeletedItemToAnyone() {
        assertTrue(undoAssignmentPushChange("dinner", null, ActivityAction.CREATE, emptyMap()).assignedIds.isEmpty())
    }

    @Test
    fun malformedHistoryIsNotGuessedAsAnAssignment() {
        assertFailsWith<SerializationException> {
            undoAssignmentPushChange("dinner", null, ActivityAction.EDIT, mapOf("modules.assignment" to "invalid"))
        }
    }
}
