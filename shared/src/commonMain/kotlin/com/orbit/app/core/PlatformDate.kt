package com.orbit.app.core

import androidx.compose.runtime.Composable
import androidx.compose.ui.text.intl.Locale
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate

/** A wall-clock date in the effective UI locale's regional format, without a time-zone conversion. */
internal expect fun formatDate(date: LocalDate, languageTag: String): String

/** The weekday and day of [date] as the locale writes them, such as "Thu 17", and "Thu, 17 Dec" [withMonth]. */
internal expect fun formatShortDate(date: LocalDate, withMonth: Boolean, languageTag: String): String

/** The month and year of [date] as the locale names them, such as "November 2026". */
internal expect fun formatMonth(date: LocalDate, languageTag: String): String

/** The abbreviated names of the days of the week, Monday first, as the locale writes them, such as "Mon", "lun". */
internal expect fun weekdayAbbreviations(languageTag: String): List<String>

/** The day weeks start on in the locale's region: Monday in Spain, Sunday in the US. */
internal expect fun firstDayOfWeek(languageTag: String): DayOfWeek

/** [date] in the platform's regional format, in the app's locale. */
@Composable
internal fun dateLabel(date: LocalDate): String = formatDate(date, Locale.current.toLanguageTag())

/** [date] as a list says it: only what differs from [today], so the month and the year are there when they are others. */
@Composable
internal fun shortDateLabel(date: LocalDate, today: LocalDate?): String =
    if (date.year == today?.year) {
        formatShortDate(date, withMonth = date.month != today.month, Locale.current.toLanguageTag())
    } else {
        dateLabel(date)
    }
