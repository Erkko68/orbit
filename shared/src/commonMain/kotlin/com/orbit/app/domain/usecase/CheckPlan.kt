package com.orbit.app.domain.usecase

import com.orbit.app.domain.model.Assignment
import com.orbit.app.domain.model.Effort
import com.orbit.app.domain.model.Item
import com.orbit.app.domain.model.ItemModules
import com.orbit.app.domain.model.ItemStatus
import com.orbit.app.domain.model.Member
import com.orbit.app.domain.model.NewItem
import com.orbit.app.domain.model.Proposal
import com.orbit.app.domain.model.recurrenceErrors
import com.orbit.app.domain.model.scheduleErrors
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlin.time.Duration

/** Advisory checks, separate from validation: none changes an item or prevents confirmation. */
sealed interface PlanWarning {
    data object Duplicate : PlanWarning
    data object ReminderAfterDate : PlanWarning
    data object NobodyAvailable : PlanWarning
    data class Overloaded(val memberId: String, val weekStart: LocalDate) : PlanWarning
}

/** Repeated reminders after the deadline are intentional; only a negative *advance* is inconsistent. */
fun scheduleWarnings(modules: ItemModules, members: List<Member>): List<PlanWarning> {
    val rotation = modules.assignment as? Assignment.Rotation
    val date = modules.schedule?.deadline
    val inRotation = members.filter { it.userId in rotation?.order.orEmpty() }
    return listOfNotNull(
        PlanWarning.ReminderAfterDate.takeIf {
            date != null && modules.reminder?.offsets.orEmpty().any { it < Duration.ZERO }
        },
        PlanWarning.NobodyAvailable.takeIf {
            rotation != null && date != null && inRotation.isNotEmpty() && inRotation.all { it.isAway(date) }
        },
    )
}

/**
 * Checks the board's current proposals against each other and the space's open items. Removed proposals are
 * excluded by the caller. Each proposal's first deadline selects a Monday–Sunday week; recurring occurrences
 * of all open items in those weeks count once at their deadline. Undated items have no weekly estimate.
 * Effort is divided among explicit current assignees; anyone/unassigned and missing effort add no guessed time.
 * A member is overloaded with twice the others' average and at least an hour more.
 * Rotations use the current assignee, as Calendar does, without predicting future turns.
 */
fun checkPlan(
    proposals: List<Proposal>,
    existing: List<Item>,
    members: List<Member>,
): Map<String, List<PlanWarning>> {
    val open = existing.filter { it.status == ItemStatus.Open }.map { NewItem(it.title, it.description, it.modules) }
    val all = open + proposals.map { it.item }
    val duplicates = all.groupingBy { duplicateKey(it.title, it.modules) }.eachCount()
    val weeks = proposals.mapNotNull { it.item.modules.schedule?.deadline?.monday() }.distinct().sorted()
    val memberIds = members.map { it.userId }.distinct().sorted()
    val overloaded = weeks.associateWith { week -> overloadedMembers(all, memberIds, week) }
    return proposals.associate { proposal ->
        val item = proposal.item
        val warnings = scheduleWarnings(item.modules, members) +
                listOfNotNull(PlanWarning.Duplicate.takeIf { duplicates.getValue(duplicateKey(item.title, item.modules)) > 1 }) +
                overloaded.flatMap { (week, ids) ->
                    ids.filter { it in item.modules.assignment?.assigneeIds.orEmpty() && item.modules.effort != null }
                        .takeIf { item.modules.deadlinesIn(week).isNotEmpty() }.orEmpty()
                        .map { PlanWarning.Overloaded(it, week) }
                }
        proposal.id to warnings
    }
}

private fun overloadedMembers(items: List<NewItem>, memberIds: List<String>, week: LocalDate): List<String> {
    if (memberIds.size < 2) return emptyList()
    val totals = memberIds.associateWith { 0.0 }.toMutableMap()
    val current = memberIds.toSet()
    items.forEach { item ->
        val assignees = item.modules.assignment?.assigneeIds.orEmpty().intersect(current)
        val minutes = item.modules.effort?.minutes?.takeIf { it in Effort.MINUTES }
        if (assignees.isNotEmpty() && minutes != null) {
            val share = minutes.toDouble() * item.modules.deadlinesIn(week).size / assignees.size
            assignees.forEach { totals[it] = totals.getValue(it) + share }
        }
    }
    return memberIds.filter { id ->
        val own = totals.getValue(id)
        val others = totals.filterKeys { it != id }.values.average()
        own >= 2 * others && own - others >= OVERLOAD_MINUTES
    }
}

private const val OVERLOAD_MINUTES = 60

private val Whitespace = Regex("\\s+")

/**
 * What two duplicates share, here and in [suggestRemovals]. A recurrence is part of the schedule's meaning;
 * descriptions, effort and assignees are not.
 */
internal fun duplicateKey(title: String, modules: ItemModules) = Triple(
    title.trim().replace(Whitespace, " ").lowercase(), modules.schedule, modules.recurrence,
)

private fun LocalDate.monday() = minus(dayOfWeek.isoDayNumber - 1, DateTimeUnit.DAY)

private fun ItemModules.deadlinesIn(first: LocalDate): List<LocalDate> {
    val schedule = schedule ?: return emptyList()
    if (scheduleErrors(schedule).isNotEmpty() || recurrenceErrors(recurrence, schedule).isNotEmpty()) return emptyList()
    val last = first.plus(6, DateTimeUnit.DAY)
    val recurrence = recurrence ?: return listOf(schedule.deadline).filter { it in first..last }
    val before = first.minus(schedule.date.daysUntil(schedule.deadline) + 1, DateTimeUnit.DAY)
    var occurrence = if (schedule.deadline >= first) schedule else nextOccurrence(schedule, recurrence, before)
    val dates = mutableListOf<LocalDate>()
    while (occurrence != null && occurrence.deadline <= last) {
        if (occurrence.deadline >= first) dates += occurrence.deadline
        occurrence = nextOccurrence(schedule, recurrence, occurrence.date)
    }
    return dates
}
