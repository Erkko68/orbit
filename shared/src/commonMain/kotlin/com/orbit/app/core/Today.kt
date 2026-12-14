package com.orbit.app.core

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import kotlin.time.Clock

/** The current day where the device is. Read it when it is needed: a ViewModel can outlive midnight. */
internal fun today(): LocalDate = Clock.System.todayIn(TimeZone.currentSystemDefault())

internal fun LocalDate.firstOfMonth(): LocalDate = LocalDate(year, month, 1)
