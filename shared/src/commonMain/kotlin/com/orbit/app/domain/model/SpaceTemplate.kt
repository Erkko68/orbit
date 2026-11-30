package com.orbit.app.domain.model

import com.orbit.app.domain.usecase.nextOccurrence
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.minus
import kotlinx.datetime.plus

/** The words a template needs. Domain code holds no language: the UI gives each key its text (#105). */
enum class TemplateText {
    FLAT, FAMILY, TRIP, TEAM,
    SHOPPING_LIST, MILK, BREAD, EGGS,
    TAKE_OUT_BINS, CLEAN_BATHROOM, PAY_RENT,
    FAMILY_DINNER, TIDY_ROOMS,
    BOOK_STAY, BOOK_TRANSPORT, PACKING_LIST, PASSPORT, CHARGER, SUNSCREEN, PLAN_ACTIVITIES,
    TEAM_MEETING, SEND_REPORT, REVIEW_BACKLOG,
}

/**
 * A ready-made way to start a space (#105): a fixed plan the user reviews and confirms like an assistant's (#75, #76).
 * Nothing is saved by choosing one.
 *
 * A template is written for a space with only its owner, so it never assigns by name or rotates (rotation needs two
 * members), and it puts no amount on a bill: only the user knows it, and they add it on the review board.
 */
enum class SpaceTemplate(val accent: Int, val title: TemplateText) {
    FLAT(0, TemplateText.FLAT),
    FAMILY(1, TemplateText.FAMILY),
    TRIP(2, TemplateText.TRIP),
    TEAM(3, TemplateText.TEAM);

    /** The plan for a new space, with every title taken from [text] and the first dates counted from [today]. */
    fun plan(today: LocalDate, text: (TemplateText) -> String): Plan {
        val anyone = ItemModules(assignment = Assignment.Anyone)
        fun item(key: TemplateText, modules: ItemModules = anyone) = NewItem(text(key), modules = modules)

        fun repeating(key: TemplateText, recurrence: Recurrence, time: LocalTime? = null): NewItem {
            // The first occurrence on or after today: occurrences count from the schedule's date, which is today.
            val first = nextOccurrence(Schedule(today), recurrence, today.minus(1, DateTimeUnit.DAY))?.date ?: today
            return item(key, anyone.with(Schedule(first, time)).with(recurrence))
        }

        fun weekly(key: TemplateText, day: DayOfWeek, time: LocalTime? = null) =
            repeating(key, Recurrence.Weeks(1, setOf(day)), time)

        fun monthly(key: TemplateText, day: Int) = repeating(key, Recurrence.Months(1, day))

        fun once(key: TemplateText, inDays: Int) =
            item(key, anyone.with(Schedule(today.plus(inDays, DateTimeUnit.DAY))))

        fun list(key: TemplateText, vararg entries: TemplateText) = item(
            key,
            ItemModules(
                checklist = Checklist(entries.mapIndexed { index, entry ->
                    ChecklistEntry(id = "entry-$index", text = text(entry), order = index)
                }),
            ),
        )

        val items = when (this) {
            FLAT -> listOf(
                weekly(TemplateText.TAKE_OUT_BINS, DayOfWeek.MONDAY),
                weekly(TemplateText.CLEAN_BATHROOM, DayOfWeek.SATURDAY),
                monthly(TemplateText.PAY_RENT, 1),
                list(TemplateText.SHOPPING_LIST, TemplateText.MILK, TemplateText.BREAD, TemplateText.EGGS),
            )
            FAMILY -> listOf(
                weekly(TemplateText.FAMILY_DINNER, DayOfWeek.SUNDAY),
                weekly(TemplateText.TIDY_ROOMS, DayOfWeek.SATURDAY),
                list(TemplateText.SHOPPING_LIST, TemplateText.MILK, TemplateText.BREAD, TemplateText.EGGS),
            )
            TRIP -> listOf(
                once(TemplateText.BOOK_STAY, 7),
                once(TemplateText.BOOK_TRANSPORT, 7),
                list(TemplateText.PACKING_LIST, TemplateText.PASSPORT, TemplateText.CHARGER, TemplateText.SUNSCREEN),
                once(TemplateText.PLAN_ACTIVITIES, 14),
            )
            TEAM -> listOf(
                weekly(TemplateText.TEAM_MEETING, DayOfWeek.MONDAY, LocalTime(10, 0)),
                weekly(TemplateText.SEND_REPORT, DayOfWeek.FRIDAY),
                repeating(TemplateText.REVIEW_BACKLOG, Recurrence.Weeks(2, setOf(DayOfWeek.WEDNESDAY))),
            )
        }
        return Plan(SpaceProposal(text(title), accent), items)
    }
}
