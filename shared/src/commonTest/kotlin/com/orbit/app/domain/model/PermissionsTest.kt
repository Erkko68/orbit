package com.orbit.app.domain.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant

class PermissionsTest {
    private val strict = Permissions(plan = false, expenses = false, invite = false)
    private val all = Permissions(plan = true, expenses = true, invite = true)

    private fun item(createdBy: String = "ana", assignment: Assignment? = null) = Item(
        "item-1", "Bins", null, ItemStatus.Open, createdBy, Instant.fromEpochSeconds(0),
        ItemModules(assignment = assignment),
    )

    @Test
    fun theDefaultsAreWhatMembersCouldDoBefore() {
        assertEquals(Permissions(plan = true, expenses = true, invite = false), Permissions())
    }

    @Test
    fun theOwnerAndAdminsMayDoEverythingAMemberWhatTheSpaceAllowsAndAnOutsiderNothing() {
        assertEquals(all, strict.forRole(Role.OWNER))
        assertEquals(all, strict.forRole(Role.ADMIN))
        assertEquals(strict, strict.forRole(Role.MEMBER))
        assertEquals(Permissions(plan = false, expenses = false, invite = false), all.forRole(null))
    }

    @Test
    fun withoutPlanningAMemberEditsOnlyWhatTheyCreated() {
        assertTrue(item(createdBy = "ben").editableBy("ben", strict))
        assertFalse(item().editableBy("ben", strict))
        assertTrue(item().editableBy("ben", Permissions()))
        assertFalse(item().editableBy(null, Permissions()))
    }

    @Test
    fun withoutPlanningAMemberDoesWhatIsTheirsOrNoOnes() {
        assertTrue(item().doableBy("ben", strict))
        assertTrue(item(assignment = Assignment.Anyone).doableBy("ben", strict))
        assertTrue(item(assignment = Assignment.ToMembers(setOf("ben", "ana"))).doableBy("ben", strict))
        assertTrue(item(assignment = Assignment.Rotation(listOf("ben", "ana"), "ben")).doableBy("ben", strict))
        assertFalse(item(assignment = Assignment.ToMembers(setOf("ana"))).doableBy("ben", strict))
        assertFalse(item(assignment = Assignment.Rotation(listOf("ben", "ana"), "ana")).doableBy("ben", strict))
        assertTrue(item(createdBy = "ben", assignment = Assignment.ToMembers(setOf("ana"))).doableBy("ben", strict))
        assertFalse(item().doableBy(null, strict))
    }
}
