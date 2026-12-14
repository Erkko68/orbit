package com.orbit.app.feature.spacehome.calendar

import com.orbit.app.core.firstOfMonth
import com.orbit.app.core.today
import com.orbit.app.domain.model.Item
import com.orbit.app.domain.model.Schedule
import com.orbit.app.domain.usecase.occurrencesBetween
import com.orbit.app.feature.spacehome.items.SpaceItem
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minus
import kotlinx.datetime.plus

/** The calendar of Tasks: the month shown and the day picked in it, with what falls on them. */
data class CalendarMonth(
    /** The first day of the month shown. */
    val month: LocalDate = today().firstOfMonth(),
    val selected: LocalDate = today(),
    /** The days of [month] that have open items. */
    val marked: Set<LocalDate> = emptySet(),
    /** The open items on [selected], then what was completed on it when that day is in the past. */
    val items: List<CalendarOccurrence> = emptyList(),
) {
    /** The month or the day shown is not [today]'s: the month offers the way back. */
    fun isAwayFrom(today: LocalDate?): Boolean =
        today != null && (selected != today || month != today.firstOfMonth())

    /** Another month, [months] away: it picks today in its own month and the 1st in any other. */
    internal fun moved(months: Int, today: LocalDate): CalendarMonth {
        val first = month.plus(months, DateTimeUnit.MONTH)
        return copy(month = first, selected = if (today.firstOfMonth() == first) today else first)
    }

    /** The month with the [open] items put on their days and what was [done] on the day picked, each as its [row]. */
    internal fun filled(open: List<Item>, done: List<Item>, row: (Item) -> SpaceItem): CalendarMonth {
        val last = month.plus(1, DateTimeUnit.MONTH).minus(1, DateTimeUnit.DAY)
        return copy(
            marked = open.flatMap { it.occurrencesBetween(month, last) }
                .flatMap { it.modules.schedule?.daysBetween(month, last).orEmpty() }.toSet(),
            items = open.flatMap { it.occurrencesBetween(selected, selected) }
                .sortedWith(compareBy({ it.modules.schedule?.date }, { it.modules.schedule?.time }))
                .map { CalendarOccurrence(row(it), requireNotNull(it.modules.schedule).date) } +
                    done.map { CalendarOccurrence(row(it), selected) },
        )
    }
}

/** A projection has its own row key; navigation still opens the stored item. */
data class CalendarOccurrence(val item: SpaceItem, val date: LocalDate) {
    val key: String get() = "${item.id}-$date-${item.done}"
}

/** The days the schedule covers between [first] and [last]. */
private fun Schedule.daysBetween(first: LocalDate, last: LocalDate): List<LocalDate> {
    val from = maxOf(date, first)
    val to = minOf(deadline, last)
    return if (from > to) emptyList() else List(from.daysUntil(to) + 1) { from.plus(it, DateTimeUnit.DAY) }
}
