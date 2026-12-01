package com.orbit.app.domain.usecase

import com.orbit.app.domain.model.Item
import com.orbit.app.domain.model.ItemModules
import com.orbit.app.domain.model.ItemStatus
import com.orbit.app.domain.model.Recurrence
import com.orbit.app.domain.model.Schedule
import kotlinx.datetime.DayOfWeek.FRIDAY
import kotlinx.datetime.DayOfWeek.MONDAY
import kotlinx.datetime.DayOfWeek.SATURDAY
import kotlinx.datetime.DayOfWeek.THURSDAY
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

class NextOccurrenceTest {

    private fun item(schedule: Schedule, recurrence: Recurrence) = Item(
        id = "bins",
        title = "Bins",
        description = null,
        status = ItemStatus.Open,
        createdBy = "ana",
        createdAt = Instant.fromEpochSeconds(0),
        modules = ItemModules(schedule = schedule, recurrence = recurrence),
    )

    private fun next(date: LocalDate, recurrence: Recurrence, after: LocalDate = date) =
        nextOccurrence(Schedule(date), recurrence, after)?.date

    @Test
    fun everyNDaysCountsFromTheSchedulesDate() {
        val monday = LocalDate(2026, 11, 2)

        assertEquals(LocalDate(2026, 11, 5), next(monday, Recurrence.Days(3)))
        // Completed late: the next one keeps the rhythm, after the day it was done.
        assertEquals(LocalDate(2026, 11, 11), next(monday, Recurrence.Days(3), after = LocalDate(2026, 11, 9)))
        // Before the schedule's date, the first occurrence is that date.
        assertEquals(monday, next(monday, Recurrence.Days(3), after = LocalDate(2026, 10, 1)))
    }

    @Test
    fun weeklyRulesCrossTheWeekBoundary() {
        val friday = LocalDate(2026, 11, 6)
        val mondayAndFriday = Recurrence.Weeks(1, setOf(MONDAY, FRIDAY))

        assertEquals(LocalDate(2026, 11, 9), next(friday, mondayAndFriday))
        assertEquals(LocalDate(2026, 11, 13), next(LocalDate(2026, 11, 9), mondayAndFriday))
        // Across a year too.
        assertEquals(LocalDate(2027, 1, 1), next(LocalDate(2026, 12, 28), mondayAndFriday))
    }

    @Test
    fun everyOtherWeekSkipsTheWeekBetween() {
        val thursday = LocalDate(2026, 11, 5)
        val rule = Recurrence.Weeks(2, setOf(MONDAY, THURSDAY))

        assertEquals(LocalDate(2026, 11, 16), next(thursday, rule))
        assertEquals(LocalDate(2026, 11, 19), next(LocalDate(2026, 11, 16), rule))
        // A late completion lands on the next week of the rhythm, not the following week.
        assertEquals(LocalDate(2026, 11, 30), next(thursday, rule, after = LocalDate(2026, 11, 20)))
    }

    @Test
    fun aWeeklyRuleStartsOnAChosenDayAfterAnOffDate() {
        val wednesday = LocalDate(2026, 11, 4)

        assertEquals(
            LocalDate(2026, 11, 7),
            next(wednesday, Recurrence.Weeks(1, setOf(SATURDAY)), after = LocalDate(2026, 11, 3))
        )
    }

    @Test
    fun theThirtyFirstFallsOnTheLastDayOfShorterMonths() {
        val rule = Recurrence.Months(1, 31)

        assertEquals(LocalDate(2026, 2, 28), next(LocalDate(2026, 1, 31), rule))
        assertEquals(LocalDate(2026, 3, 31), next(LocalDate(2026, 2, 28), rule))
        assertEquals(LocalDate(2026, 4, 30), next(LocalDate(2026, 3, 31), rule))
    }

    @Test
    fun leapYearsKeepTheTwentyNinth() {
        assertEquals(LocalDate(2028, 2, 29), next(LocalDate(2028, 1, 31), Recurrence.Months(1, 31)))
        assertEquals(LocalDate(2028, 2, 29), next(LocalDate(2027, 2, 28), Recurrence.Months(12, 29)))
        assertEquals(LocalDate(2029, 2, 28), next(LocalDate(2028, 2, 29), Recurrence.Months(12, 29)))
    }

    @Test
    fun everyNMonthsCountsFromTheSchedulesMonth() {
        val rule = Recurrence.Months(3, 15)

        assertEquals(LocalDate(2027, 1, 15), next(LocalDate(2026, 10, 15), rule))
        // Completed much later: the next quarter's 15th after that day.
        assertEquals(LocalDate(2027, 7, 15), next(LocalDate(2026, 10, 15), rule, after = LocalDate(2027, 4, 20)))
        // A start after the day of the month waits for the next month of the rhythm.
        assertEquals(LocalDate(2027, 1, 15), next(LocalDate(2026, 10, 20), rule, after = LocalDate(2026, 10, 19)))
    }

    @Test
    fun theEndDateIsTheLastPossibleOccurrence() {
        val monday = LocalDate(2026, 11, 2)

        assertEquals(LocalDate(2026, 11, 9), next(monday, Recurrence.Days(7, until = LocalDate(2026, 11, 9))))
        assertNull(next(monday, Recurrence.Days(7, until = LocalDate(2026, 11, 8))))
        assertNull(next(monday, Recurrence.Months(1, 2, until = LocalDate(2026, 12, 1))))
    }

    @Test
    fun aWindowMovesWithItsStartAndKeepsTimeAndDuration() {
        val window = Schedule(LocalDate(2026, 11, 6), endDate = LocalDate(2026, 11, 8))
        val timed = Schedule(LocalDate(2026, 11, 6), time = LocalTime(20, 0), duration = 30.minutes)

        assertEquals(
            Schedule(LocalDate(2026, 11, 13), endDate = LocalDate(2026, 11, 15)),
            nextOccurrence(window, Recurrence.Weeks(1, setOf(FRIDAY)), after = window.date),
        )
        assertEquals(
            timed.copy(date = LocalDate(2026, 11, 7)),
            nextOccurrence(timed, Recurrence.Days(1), after = timed.date),
        )
    }

    @Test
    fun aRuleThatNeverRepeatsHasNoNextOccurrence() {
        val friday = LocalDate(2026, 11, 6)

        assertNull(next(friday, Recurrence.Weeks(1, emptySet())))
        assertFailsWith<IllegalArgumentException> { next(friday, Recurrence.Days(0)) }
    }

    @Test
    fun completingOnTimeOrLateMovesPastBothTheDateAndToday() {
        val friday = LocalDate(2026, 11, 6)
        val weekly = ItemModules(schedule = Schedule(friday), recurrence = Recurrence.Weeks(1, setOf(FRIDAY)))

        assertEquals(Schedule(LocalDate(2026, 11, 13)), weekly.rolledForward(today = LocalDate(2026, 11, 4)))
        assertEquals(Schedule(LocalDate(2026, 11, 20)), weekly.rolledForward(today = LocalDate(2026, 11, 14)))
        assertNull(ItemModules(schedule = Schedule(friday)).rolledForward(friday))
        assertNull(weekly.copy(recurrence = Recurrence.Days(1, until = friday)).rolledForward(friday))
    }

    @Test
    fun occurrencesIncludeEachStartInTheMonthAndKeepWindows() {
        val occurrences = item(
            schedule = Schedule(LocalDate(2026, 1, 30), endDate = LocalDate(2026, 2, 1)),
            recurrence = Recurrence.Months(1, 30),
        ).occurrencesBetween(LocalDate(2026, 2, 1), LocalDate(2026, 3, 31))

        assertEquals(
            listOf(
                Schedule(LocalDate(2026, 1, 30), endDate = LocalDate(2026, 2, 1)),
                Schedule(LocalDate(2026, 2, 28), endDate = LocalDate(2026, 3, 2)),
                Schedule(LocalDate(2026, 3, 30), endDate = LocalDate(2026, 4, 1)),
            ),
            occurrences.map { requireNotNull(it.modules.schedule) },
        )
    }

    @Test
    fun dailyOccurrencesRespectBothBoundsAndUntil() {
        val start = LocalDate(2026, 12, 28)
        val recurring = item(Schedule(start), Recurrence.Days(2, until = LocalDate(2027, 1, 3)))
        val occurrences = recurring.occurrencesBetween(LocalDate(2026, 12, 30), LocalDate(2027, 1, 31))
        assertEquals(
            listOf(LocalDate(2026, 12, 30), LocalDate(2027, 1, 1), LocalDate(2027, 1, 3)),
            occurrences.map { it.modules.schedule?.date })
        assertEquals(listOf("bins"), occurrences.map { it.id }.distinct())
        assertEquals(Schedule(start), recurring.modules.schedule)
        assertEquals(emptyList(), recurring.occurrencesBetween(LocalDate(2027, 2, 1), LocalDate(2027, 1, 1)))
        assertEquals(emptyList(), recurring.occurrencesBetween(LocalDate(2027, 1, 4), LocalDate(2027, 2, 1)))
    }

    @Test
    fun projectionsKeepTheFortnightAnchorAcrossMonths() {
        val recurring = item(Schedule(LocalDate(2026, 11, 5)), Recurrence.Weeks(2, setOf(MONDAY, THURSDAY)))
        assertEquals(
            listOf(LocalDate(2026, 11, 30), LocalDate(2026, 12, 3), LocalDate(2026, 12, 14), LocalDate(2026, 12, 17)),
            recurring.occurrencesBetween(LocalDate(2026, 11, 30), LocalDate(2026, 12, 20))
                .map { it.modules.schedule?.date })
    }

    @Test
    fun distantMonthlyProjectionsKeepLeapDaysTimeAndDuration() {
        val schedule = Schedule(LocalDate(2026, 1, 31), time = LocalTime(20, 0), duration = 30.minutes)
        val recurring = item(schedule, Recurrence.Months(1, 31))
        assertEquals(
            listOf(schedule.copy(date = LocalDate(2028, 2, 29)), schedule.copy(date = LocalDate(2028, 3, 31))),
            recurring.occurrencesBetween(LocalDate(2028, 2, 1), LocalDate(2028, 3, 31)).map { it.modules.schedule })
    }

    @Test
    fun overlappingWindowsIncludeStartsBeforeTheRequestedDay() {
        val recurring = item(Schedule(LocalDate(2026, 1, 1), endDate = LocalDate(2026, 1, 4)), Recurrence.Days(2))
        assertEquals(
            listOf(LocalDate(2026, 2, 2), LocalDate(2026, 2, 4)),
            recurring.occurrencesBetween(LocalDate(2026, 2, 4), LocalDate(2026, 2, 4))
                .map { it.modules.schedule?.date })
    }

    @Test
    fun undatedAndNonRecurringItemsKeepTheirExistingMeaning() {
        val start = LocalDate(2026, 11, 2)
        val plain = item(Schedule(start, endDate = LocalDate(2026, 11, 4)), Recurrence.Days(1))
            .copy(modules = ItemModules(schedule = Schedule(start, endDate = LocalDate(2026, 11, 4))))
        assertEquals(listOf(plain), plain.occurrencesBetween(LocalDate(2026, 11, 4), LocalDate(2026, 11, 5)))
        assertEquals(emptyList(), plain.occurrencesBetween(LocalDate(2026, 11, 5), LocalDate(2026, 11, 6)))
        assertEquals(emptyList(), plain.copy(modules = ItemModules()).occurrencesBetween(start, start))
    }
}
