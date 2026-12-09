package com.orbit.app.data.repository

import com.orbit.app.domain.model.Assignment
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ItemPushChangeTest {
    @Test
    fun combinesTheCompletionAndOnlyTheNewTurn() {
        val before = Assignment.Rotation(listOf("ana", "bo"), "ana")
        val change = assignmentPushChange("dinner", before, before.copy(current = "bo"), completed = true)
        assertTrue(change.completed)
        assertTrue(change.turn)
        assertEquals(setOf("bo"), change.assignedIds)
    }

    @Test
    fun anOrdinaryAssignmentHasNoTurnLabel() {
        val change = assignmentPushChange("dinner", null, Assignment.ToMembers(setOf("bo")))
        assertFalse(change.turn)
        assertFalse(change.completed)
        assertEquals(setOf("bo"), change.assignedIds)
    }
}
