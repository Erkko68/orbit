package com.orbit.app.domain.usecase

import com.orbit.app.domain.model.Assignment
import com.orbit.app.domain.model.AssignmentRecord
import com.orbit.app.domain.model.Item
import com.orbit.app.domain.model.ItemModules
import com.orbit.app.domain.model.ItemStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant

class AssignmentReplyTest {
    private fun item(assignment: Assignment?, record: AssignmentRecord = AssignmentRecord()) = Item(
        id = "i",
        title = "Bins",
        description = null,
        status = ItemStatus.Open,
        createdBy = "ana",
        createdAt = Instant.fromEpochSeconds(1),
        modules = ItemModules(assignment = assignment),
        assignmentRecord = record,
    )

    private val given = item(Assignment.ToMembers(setOf("bo")), AssignmentRecord(assignedBy = "ana"))

    @Test
    fun anAssigneeOfSomeoneElseMustReplyUntilTheyAccept() {
        assertTrue(given.mustReply("bo"))
        assertFalse(given.copy(assignmentRecord = AssignmentRecord("ana", acceptedBy = setOf("bo"))).mustReply("bo"))
    }

    @Test
    fun noReplyIsAskedForYourOwnItemAnOldItemOrAnAssignmentThatIsNotYours() {
        assertFalse(given.mustReply("ana"))
        assertFalse(given.mustReply("cy"))
        assertFalse(item(Assignment.ToMembers(setOf("bo"))).mustReply("bo"))
        assertFalse(item(Assignment.Anyone, AssignmentRecord("ana")).mustReply("bo"))
    }

    @Test
    fun aRotationTurnAsksNoReplyButCanBeDeclined() {
        val rotation = item(Assignment.Rotation(listOf("ana", "bo"), "bo"), AssignmentRecord("ana"))
        assertFalse(rotation.mustReply("bo"))
        assertTrue(rotation.canDecline("bo"))
        assertFalse(rotation.canDecline("ana"))
    }

    @Test
    fun onlyWhoGotTheItemFromSomeoneElseCanDeclineIt() {
        assertTrue(given.canDecline("bo"))
        assertFalse(given.canDecline("ana"))
        assertFalse(given.canDecline("cy"))
        assertFalse(item(Assignment.ToMembers(setOf("bo"))).canDecline("bo"))
        assertFalse(item(Assignment.Anyone).canDecline("bo"))
        assertFalse(item(null).canDecline("bo"))
    }

    @Test
    fun givingTheItemToSomeoneStampsWhoDidIt() {
        val after = Assignment.ToMembers(setOf("bo"))
        assertEquals(AssignmentRecord("ana"), recordAfterWrite(null, AssignmentRecord(), after, "ana"))
    }

    @Test
    fun givingItToYourselfAloneKeepsWhoGaveItBefore() {
        val before = Assignment.ToMembers(setOf("bo"))
        val record = AssignmentRecord("ana", acceptedBy = setOf("bo"))
        val after = Assignment.ToMembers(setOf("bo", "cy"))
        val stamped = recordAfterWrite(before, record, after, actor = "cy")
        assertEquals("ana", stamped.assignedBy)
        assertEquals(setOf("bo"), stamped.acceptedBy)
    }

    @Test
    fun addingSomeoneElseMakesTheWriterTheOneWhoGaveIt() {
        val before = Assignment.ToMembers(setOf("bo"))
        val record = AssignmentRecord("ana", acceptedBy = setOf("bo"))
        val stamped = recordAfterWrite(before, record, Assignment.ToMembers(setOf("bo", "cy")), actor = "dee")
        assertEquals("dee", stamped.assignedBy)
        assertEquals(setOf("bo"), stamped.acceptedBy)
    }

    @Test
    fun aReplyOfWhoLostTheItemGoesAndAGivenAgainDeclineIsCleared() {
        val record = AssignmentRecord("ana", acceptedBy = setOf("bo", "cy"), declinedBy = setOf("dee"))
        val stamped = recordAfterWrite(
            Assignment.ToMembers(setOf("bo", "cy")), record, Assignment.ToMembers(setOf("bo", "dee")), "ana",
        )
        assertEquals(setOf("bo"), stamped.acceptedBy)
        assertTrue(stamped.declinedBy.isEmpty())
    }

    @Test
    fun takingTheAssignmentOffForgetsTheRecord() {
        assertEquals(AssignmentRecord(), recordAfterWrite(given.modules.assignment, given.assignmentRecord, null, "ana"))
    }

    @Test
    fun decliningLeavesTheOtherAssigneesAndRecordsTheRefusal() {
        val assignment = Assignment.ToMembers(setOf("bo", "cy"))
        val record = AssignmentRecord("ana", acceptedBy = setOf("bo", "cy"))
        val (after, kept) = declined(assignment, record, "bo", turn = null)
        assertEquals(Assignment.ToMembers(setOf("cy")), after)
        assertEquals(AssignmentRecord("ana", acceptedBy = setOf("cy"), declinedBy = setOf("bo")), kept)
    }

    @Test
    fun theLastAssigneeToDeclineLeavesTheItemAnyonesAndKeepsWhoRefused() {
        val (after, kept) = declined(Assignment.ToMembers(setOf("bo")), AssignmentRecord("ana"), "bo", turn = null)
        assertEquals(Assignment.Anyone, after)
        assertEquals(setOf("bo"), kept.declinedBy)
        assertEquals("ana", kept.assignedBy)
    }

    @Test
    fun decliningARotationPassesTheTurnAndRecordsNothing() {
        val rotation = Assignment.Rotation(listOf("ana", "bo", "cy"), "bo")
        val record = AssignmentRecord("ana")
        val (after, kept) = declined(rotation, record, "bo", turn = "cy")
        assertEquals(rotation.copy(current = "cy"), after)
        assertEquals(record, kept)
    }
}
