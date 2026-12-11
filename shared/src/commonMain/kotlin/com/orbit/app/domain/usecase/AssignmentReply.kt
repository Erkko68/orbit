package com.orbit.app.domain.usecase

import com.orbit.app.domain.model.Assignment
import com.orbit.app.domain.model.AssignmentRecord
import com.orbit.app.domain.model.Item

/**
 * [userId] has the item from someone else and has not answered: it is a `member` assignment that names them, written by
 * another member, and they are not among those who accepted. A rotation's turn and an item the user gave themselves
 * ask for nothing (ADR 0025).
 */
fun AssignmentRecord.mustReply(assignment: Assignment?, userId: String): Boolean {
    if (assignment !is Assignment.ToMembers) return false
    val by = assignedBy ?: return false
    return userId in assignment.assigneeIds && by != userId && userId !in acceptedBy
}

/**
 * [userId] may refuse the item: they have it from someone else, or it is their turn in a rotation. Someone who gave
 * themselves the item just takes it off.
 */
fun AssignmentRecord.canDecline(assignment: Assignment?, userId: String): Boolean = when (assignment) {
    is Assignment.ToMembers -> assignedBy.let { it != null && it != userId } && userId in assignment.assigneeIds
    is Assignment.Rotation -> assignment.current == userId
    else -> false
}

fun Item.mustReply(userId: String): Boolean = assignmentRecord.mustReply(modules.assignment, userId)

fun Item.canDecline(userId: String): Boolean = assignmentRecord.canDecline(modules.assignment, userId)

/** The record of an assignment [before] when [actor] writes [after]: who wrote it, and the answers still standing. */
fun recordAfterWrite(
    before: Assignment?,
    record: AssignmentRecord,
    after: Assignment?,
    actor: String,
): AssignmentRecord {
    if (after == null) return AssignmentRecord()
    val assignees = after.assigneeIds
    val given = newAssignees(before, after)
    // Giving it to yourself alone is no one else's doing: whoever wrote it before keeps being the one who did.
    val byOthers = given.any { it != actor }
    return AssignmentRecord(
        assignedBy = if (byOthers || (record.assignedBy == null && given.isNotEmpty())) actor else record.assignedBy,
        acceptedBy = record.acceptedBy.intersect(assignees) - given,
        declinedBy = record.declinedBy - assignees,
    )
}

/** The assignment and record once [userId] declines: a `member` item loses them, a rotation passes to [turn]. */
fun declined(
    assignment: Assignment,
    record: AssignmentRecord,
    userId: String,
    turn: String?,
): Pair<Assignment, AssignmentRecord> = when (assignment) {
    is Assignment.Rotation ->
        assignment.copy(current = turn ?: assignment.current) to record
    is Assignment.ToMembers -> {
        val left = assignment.assigneeIds - userId
        val next = if (left.isEmpty()) Assignment.Anyone else Assignment.ToMembers(left)
        next to record.copy(acceptedBy = record.acceptedBy - userId, declinedBy = record.declinedBy + userId)
    }
    Assignment.Anyone -> assignment to record
}
