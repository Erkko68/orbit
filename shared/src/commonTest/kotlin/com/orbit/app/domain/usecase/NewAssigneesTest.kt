package com.orbit.app.domain.usecase

import com.orbit.app.domain.model.Assignment
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class NewAssigneesTest {
    @Test
    fun onlyNewMembersGainResponsibility() {
        assertEquals(
            setOf("bo"),
            newAssignees(Assignment.ToMembers(setOf("ana")), Assignment.ToMembers(setOf("ana", "bo")))
        )
        assertEquals(setOf("ana"), newAssignees(null, Assignment.ToMembers(setOf("ana"))))
        assertTrue(newAssignees(Assignment.ToMembers(setOf("ana")), Assignment.ToMembers(setOf("ana"))).isEmpty())
    }

    @Test
    fun aRotationNotifiesOnlyItsNewCurrentMember() {
        val rotation = Assignment.Rotation(listOf("ana", "bo", "cy"), "ana")
        assertEquals(setOf("bo"), newAssignees(rotation, rotation.copy(current = "bo")))
        assertTrue(newAssignees(rotation, rotation.copy(order = listOf("ana", "cy", "bo"))).isEmpty())
        assertEquals(setOf("ana"), newAssignees(null, rotation))
    }

    @Test
    fun removingAnAssignmentOrMakingItAnyoneNotifiesNobody() {
        val before = Assignment.ToMembers(setOf("ana"))
        assertTrue(newAssignees(before, null).isEmpty())
        assertTrue(newAssignees(before, Assignment.Anyone).isEmpty())
        assertTrue(newAssignees(null, Assignment.Anyone).isEmpty())
    }
}
