package com.orbit.app.domain.model

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

class AgendaTest {

    private val monday = LocalDate(2026, 11, 2)
    private val tuesday = LocalDate(2026, 11, 3)
    private val wednesday = LocalDate(2026, 11, 4)
    private val thursday = LocalDate(2026, 11, 5)
    private val friday = LocalDate(2026, 11, 6)
    private val sunday = LocalDate(2026, 11, 8)
    private val nextMonday = LocalDate(2026, 11, 9)

    private fun item(id: String, schedule: Schedule?, status: ItemStatus = ItemStatus.Open) = Item(
        id = id,
        title = id,
        description = null,
        status = status,
        createdBy = "ana",
        createdAt = Instant.fromEpochSeconds(0),
        modules = ItemModules(schedule = schedule),
    )

    /** The overdue ids, then each day's. */
    private fun Agenda.ids() = listOf(null to overdue.map { it.id }) + days.map { day -> day.date to day.items.map { it.id } }

    @Test
    fun sortsOpenItemsIntoOverdueAndEachDayInTheOrderTheyStart() {
        val items = listOf(
            item("evening", Schedule(wednesday, time = LocalTime(18, 0))),
            item("sunday", Schedule(sunday)),
            item("all day", Schedule(wednesday)),
            item("monday", Schedule(monday)),
            item("window ended", Schedule(monday, endDate = tuesday)),
            item("window open", Schedule(monday, endDate = friday)),
            item("thursday", Schedule(thursday)),
            item("next week", Schedule(nextMonday)),
            item("undated", null),
            item("done", Schedule(wednesday), ItemStatus.Done("ana", Instant.fromEpochSeconds(0))),
        )

        assertEquals(
            listOf(
                null to listOf("monday", "window ended"),
                wednesday to listOf("window open", "all day", "evening"),
                thursday to listOf("thursday"),
                sunday to listOf("sunday"),
            ),
            agendaOf(items, wednesday).ids(),
        )
    }

    @Test
    fun aScheduleCoversTheDaysFromItsDateToItsDeadline() {
        val window = Schedule(monday, endDate = wednesday)

        assertEquals(listOf(false, true, true, true, false), listOf(LocalDate(2026, 11, 1), monday, tuesday, wednesday, thursday).map(window::covers))
        assertEquals(listOf(true, false), listOf(monday, tuesday).map(Schedule(monday)::covers))
    }

    @Test
    fun theWeekEndsOnSunday() {
        assertEquals(sunday, endOfWeek(monday))
        assertEquals(sunday, endOfWeek(wednesday))
        assertEquals(sunday, endOfWeek(sunday))
        assertEquals(LocalDate(2027, 1, 3), endOfWeek(LocalDate(2026, 12, 31)))
    }

    @Test
    fun onSundayNextWeekIsNotThisWeek() {
        val items = listOf(item("sunday", Schedule(sunday)), item("monday", Schedule(nextMonday)))

        assertEquals(listOf(null to emptyList(), sunday to listOf("sunday")), agendaOf(items, sunday).ids())
    }

    @Test
    fun theSameMomentIsADifferentDayInAnotherTimeZone() {
        val madrid = TimeZone.of("Europe/Madrid")
        val losAngeles = TimeZone.of("America/Los_Angeles")
        // Thursday 00:30 in Madrid is still Wednesday afternoon in Los Angeles.
        val now = LocalDateTime(thursday, LocalTime(0, 30)).toInstant(madrid)
        val items = listOf(item("thursday", Schedule(thursday)))

        // Today in Madrid, tomorrow in Los Angeles: the day's section is the same date, today only in Madrid.
        assertEquals(thursday, now.dayIn(madrid))
        assertEquals(wednesday, now.dayIn(losAngeles))
        assertEquals(listOf(null to emptyList(), thursday to listOf("thursday")), agendaOf(items, now.dayIn(madrid)).ids())
        assertEquals(listOf(null to emptyList(), thursday to listOf("thursday")), agendaOf(items, now.dayIn(losAngeles)).ids())
    }

    @Test
    fun theWeekTurnsOverAtEachPhonesMidnight() {
        // Monday 00:30 in Madrid: a new week there, still last Sunday in Los Angeles.
        val now = LocalDateTime(nextMonday, LocalTime(0, 30)).toInstant(TimeZone.of("Europe/Madrid"))

        assertEquals(LocalDate(2026, 11, 15), endOfWeek(now.dayIn(TimeZone.of("Europe/Madrid"))))
        assertEquals(sunday, endOfWeek(now.dayIn(TimeZone.of("America/Los_Angeles"))))
    }

    private fun Instant.dayIn(zone: TimeZone) = toLocalDateTime(zone).date

    @Test
    fun movingAScheduleKeepsItsWindowAndItsTime() {
        val window = Schedule(LocalDate(2030, 1, 7), LocalTime(9, 0), endDate = LocalDate(2030, 1, 9))
        assertEquals(
            Schedule(LocalDate(2030, 1, 3), LocalTime(9, 0), endDate = LocalDate(2030, 1, 5)),
            window.movedTo(LocalDate(2030, 1, 3)),
        )
        assertEquals(Schedule(LocalDate(2030, 2, 1)), Schedule(LocalDate(2030, 1, 7)).movedTo(LocalDate(2030, 2, 1)))
    }
}
