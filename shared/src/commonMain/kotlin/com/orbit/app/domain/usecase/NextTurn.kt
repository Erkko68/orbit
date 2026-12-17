package com.orbit.app.domain.usecase

import com.orbit.app.domain.model.Assignment
import com.orbit.app.domain.model.Item
import com.orbit.app.domain.model.ItemStatus
import com.orbit.app.domain.model.Member
import kotlinx.datetime.LocalDate

/**
 * Whose turn it is after [rotation]'s current one, for the occurrence that falls on [on] (ADR 0015): the next member
 * in the order who is still in the space and not away that day. Members who left are skipped. When everyone else is
 * away the current member keeps it, and when the current member left too, the next member in the order has it
 * whether away or not. With nobody left in the space, nobody changes. A fair rotation passes its [load] (see
 * [turnLoad]) and picks the available member with the least, using this same cyclic order to break ties; with no
 * load everyone ties, which is round-robin. On a decline, the current member is not a candidate and keeps the turn
 * if nobody else is available.
 */
fun nextTurn(
    rotation: Assignment.Rotation,
    members: List<Member>,
    on: LocalDate,
    load: Map<String, Long> = emptyMap(),
    declining: Boolean = false,
): String {
    val inSpace = members.associateBy { it.userId }
    val order = rotation.order
    val position = order.indexOf(rotation.current)
    // A current member outside the order (position -1) starts it from the first.
    val after = List(order.size) { order[(position + 1 + it) % order.size] }.filter { it in inSpace }
    val available = after.filter { !inSpace.getValue(it).isAway(on) && (!declining || it != rotation.current) }
    return available.minByOrNull { load[it] ?: 0L }
        ?: rotation.current.takeIf { declining || it in inSpace }
        ?: after.firstOrNull()
        ?: rotation.current
}

/**
 * What a fair turn weighs (ADR 0015): the effort each member did in the window, from [shares], plus the effort of the
 * open [items] that are theirs alone, but [itemId], whose turn is being decided. Counting what members already hold
 * keeps several fair items passed on the same day from all landing on whoever did the least.
 */
fun turnLoad(shares: List<EffortShare>, items: List<Item>, itemId: String): Map<String, Long> {
    val held = items.mapNotNull { item ->
        val minutes = item.modules.effort?.minutes?.takeIf { item.id != itemId && item.status == ItemStatus.Open }
        val holder = item.modules.assignment?.assigneeIds?.singleOrNull()
        if (minutes != null && holder != null) holder to minutes.toLong() else null
    }
    return (shares.map { it.memberId to it.minutes } + held).groupBy({ it.first }, { it.second }).mapValues { it.value.sum() }
}
