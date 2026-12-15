package com.orbit.app.domain.usecase

import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.plus

/** When a filtered list's things fall: any time, or the day, week or month [today] is in. */
enum class DateRange {
    ANY, TODAY, WEEK, MONTH;

    // ponytail: weeks start on Monday (ISO); follow the locale's first day if users ask.
    fun start(today: LocalDate): LocalDate = when (this) {
        ANY -> LocalDate(1, 1, 1)
        TODAY -> today
        WEEK -> today.minus(DatePeriod(days = today.dayOfWeek.isoDayNumber - 1))
        MONTH -> LocalDate(today.year, today.month, 1)
    }

    fun end(today: LocalDate): LocalDate = when (this) {
        ANY -> LocalDate(9999, 12, 31)
        TODAY -> today
        WEEK -> start(today).plus(DatePeriod(days = 6))
        MONTH -> start(today).plus(DatePeriod(months = 1)).minus(DatePeriod(days = 1))
    }

    /** Something dated [date] happened in the range, as an expense does. */
    fun contains(date: LocalDate, today: LocalDate): Boolean = this == ANY || date in start(today)..end(today)

    /** Something due on [date] is to be done by the end of the range: what is late counts, what has no day does not. */
    fun dueBy(date: LocalDate?, today: LocalDate): Boolean = this == ANY || date != null && date <= end(today)
}
