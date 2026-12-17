package com.orbit.app.domain.usecase

import com.orbit.app.domain.model.Assignment
import com.orbit.app.domain.model.Member
import kotlinx.datetime.LocalDate

/**
 * Whose turn it is after [rotation]'s current one, for the occurrence that falls on [on] (ADR 0015): the next member
 * in the order who is still in the space and not away that day. Members who left are skipped. When everyone else is
 * away the current member keeps it, and when the current member left too, the next member in the order has it
 * whether away or not. With nobody left in the space, nobody changes. A fair rotation picks the available member
 * with the least effort (the shares have the same denominator), using this same cyclic order to break ties.
 * On a decline, the current member is not a candidate and keeps the turn if nobody else is available.
 */
fun nextTurn(
    rotation: Assignment.Rotation,
    members: List<Member>,
    on: LocalDate,
    shares: List<EffortShare> = emptyList(),
    declining: Boolean = false,
): String {
    val inSpace = members.associateBy { it.userId }
    val order = rotation.order
    val position = order.indexOf(rotation.current)
    val after = List(order.size) { order[(position + 1 + it) % order.size] }
        .let { if (position < 0) order else it }
        .filter { it in inSpace }
    val available = after.filter { !inSpace.getValue(it).isAway(on) && (!declining || it != rotation.current) }
    val next = if (rotation.fair) {
        val effort = shares.associate { it.memberId to it.points }
        available.minByOrNull { effort[it] ?: 0L }
    } else {
        available.firstOrNull()
    }
    return next
        ?: rotation.current.takeIf { declining || it in inSpace }
        ?: after.firstOrNull()
        ?: rotation.current
}
