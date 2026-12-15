package com.orbit.app.domain.usecase

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DateRangeTest {
    // A Tuesday.
    private val today = LocalDate(2026, 12, 15)

    @Test
    fun periodsAreTheDayTheMondayWeekAndTheMonthOfToday() {
        assertEquals(today..today, DateRange.TODAY.start(today)..DateRange.TODAY.end(today))
        assertEquals(LocalDate(2026, 12, 14)..LocalDate(2026, 12, 20), DateRange.WEEK.start(today)..DateRange.WEEK.end(today))
        assertEquals(LocalDate(2026, 12, 1)..LocalDate(2026, 12, 31), DateRange.MONTH.start(today)..DateRange.MONTH.end(today))
        assertEquals(LocalDate(2027, 2, 28), DateRange.MONTH.end(LocalDate(2027, 2, 10)))
    }

    @Test
    fun containsIsInsideThePeriodAndAnyHoldsEverything() {
        assertTrue(DateRange.MONTH.contains(LocalDate(2026, 12, 31), today))
        assertFalse(DateRange.MONTH.contains(LocalDate(2026, 11, 30), today))
        assertFalse(DateRange.TODAY.contains(LocalDate(2026, 12, 14), today))
        assertTrue(DateRange.ANY.contains(LocalDate(1990, 1, 1), today))
    }
}
