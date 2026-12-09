package com.orbit.app.feature.item.assignment

import com.orbit.app.domain.model.Assignment
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AssignmentChangeTest {
    private val rotation = Assignment.Rotation(listOf("a", "b", "c"), "a")

    @Test
    fun togglingAddsAndRemovesMembersAndEndsOnNobody() {
        val first = null.toggled("a")
        assertEquals(AssignmentChange(Assignment.ToMembers(setOf("a"))), first)
        val both = first?.assignment.toggled("b")
        assertEquals(AssignmentChange(Assignment.ToMembers(setOf("a", "b"))), both)
        assertEquals(AssignmentChange(Assignment.ToMembers(setOf("b"))), both?.assignment.toggled("a"))
        assertEquals(AssignmentChange(null), first?.assignment.toggled("a"))
        assertEquals(AssignmentChange(Assignment.ToMembers(setOf("a"))), Assignment.Anyone.toggled("a"))
    }

    @Test
    fun togglingInARotationOnlyAddsToTheOrder() {
        assertNull(rotation.toggled("b"))
        assertEquals(
            AssignmentChange(rotation.copy(order = listOf("a", "b", "c", "d"))),
            rotation.toggled("d"),
        )
    }

    @Test
    fun rotationStartsOnThoseWhoHaveItOnEveryoneOtherwise() {
        val everyone = listOf("a", "b", "c")
        assertEquals(
            AssignmentChange(Assignment.Rotation(listOf("a", "c"), "a")),
            Assignment.ToMembers(setOf("a", "c")).rotated(everyone),
        )
        assertEquals(
            AssignmentChange(Assignment.Rotation(listOf("b", "a", "c"), "b")),
            Assignment.ToMembers(setOf("b")).rotated(everyone),
        )
        assertEquals(AssignmentChange(Assignment.Rotation(everyone, "a")), null.rotated(everyone))
        assertNull(null.rotated(listOf("a")))
    }

    @Test
    fun stoppingARotationKeepsTheOneWhoseTurnItIs() {
        assertEquals(
            AssignmentChange(Assignment.ToMembers(setOf("a"))),
            rotation.rotated(listOf("a", "b", "c")),
        )
    }

    @Test
    fun turnGoesOnlyToAnotherMemberOfTheRotation() {
        assertEquals(AssignmentChange(rotation.copy(current = "b")), rotation.withTurn("b"))
        assertNull(rotation.withTurn("a"))
        assertNull(rotation.withTurn("z"))
    }

    @Test
    fun movingSwapsNeighboursAndStaysInsideTheOrder() {
        assertEquals(
            AssignmentChange(rotation.copy(order = listOf("b", "a", "c"))),
            rotation.moved("a", later = true),
        )
        assertEquals(
            AssignmentChange(rotation.copy(order = listOf("a", "c", "b"))),
            rotation.moved("c", later = false),
        )
        assertNull(rotation.moved("a", later = false))
        assertNull(rotation.moved("c", later = true))
        assertNull(rotation.moved("z", later = true))
    }

    @Test
    fun anyoneToggles() {
        assertEquals(AssignmentChange(Assignment.Anyone), null.anyones())
        assertEquals(AssignmentChange(null), Assignment.Anyone.anyones())
        assertEquals(AssignmentChange(Assignment.Anyone), Assignment.ToMembers(setOf("a")).anyones())
    }
}
