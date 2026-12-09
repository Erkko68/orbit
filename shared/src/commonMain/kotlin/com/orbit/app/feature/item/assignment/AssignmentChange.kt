package com.orbit.app.feature.item.assignment

import com.orbit.app.domain.model.Assignment

/**
 * What an edit of who has the item comes to: the [assignment] to write, or none to remove it. An edit that changes
 * nothing is no change at all (null), so nothing is written for it.
 */
internal data class AssignmentChange(val assignment: Assignment?)

/** Gives the item to [memberId] too, or takes it off them. In a rotation it adds them to the order. */
internal fun Assignment?.toggled(memberId: String): AssignmentChange? {
    if (this is Assignment.Rotation) {
        return if (memberId in order) null else AssignmentChange(copy(order = order + memberId))
    }
    val picked = this?.assigneeIds.orEmpty()
    val next = if (memberId in picked) picked - memberId else picked + memberId
    return AssignmentChange(if (next.isEmpty()) null else Assignment.ToMembers(next))
}

/**
 * Makes the members take turns, or has them stop: the one whose turn it is keeps the item. A rotation starts on the
 * members who have it, or on everyone ([members], in their order) when fewer than two do, with the first of them having
 * the turn. It does not start on fewer than two members.
 */
internal fun Assignment?.rotated(members: List<String>): AssignmentChange? {
    if (this is Assignment.Rotation) return AssignmentChange(Assignment.ToMembers(assigneeIds))
    val have = this?.assigneeIds.orEmpty()
    val picked = members.filter { it in have }
    val order = if (picked.size >= 2) picked else listOfNotNull(picked.firstOrNull()) + members.filter { it !in picked }
    if (order.size < 2) return null
    return AssignmentChange(Assignment.Rotation(order, order.first()))
}

/** Gives [memberId], who is in the rotation, the turn now. */
internal fun Assignment.Rotation.withTurn(memberId: String): AssignmentChange? =
    if (memberId in order && memberId != current) AssignmentChange(copy(current = memberId)) else null

/** Moves [memberId] one place earlier in the order, or one later when [later]. */
internal fun Assignment.Rotation.moved(memberId: String, later: Boolean): AssignmentChange? {
    val from = order.indexOf(memberId)
    val to = if (later) from + 1 else from - 1
    if (from < 0 || to !in order.indices) return null
    val moved = order.toMutableList().also { it[from] = it[to]; it[to] = memberId }
    return AssignmentChange(copy(order = moved))
}

/** Makes the item anyone's, or nobody's if it already was. */
internal fun Assignment?.anyones(): AssignmentChange =
    AssignmentChange(if (this == Assignment.Anyone) null else Assignment.Anyone)
