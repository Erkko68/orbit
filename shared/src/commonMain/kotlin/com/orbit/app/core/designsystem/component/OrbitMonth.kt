package com.orbit.app.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.intl.Locale
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.orbit.app.core.designsystem.theme.OrbitSpacing
import com.orbit.app.core.designsystem.theme.OrbitTheme
import com.orbit.app.core.firstDayOfWeek
import com.orbit.app.core.formatMonth
import com.orbit.app.core.weekdayAbbreviations
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus

private const val DAYS_IN_WEEK = 7
private val SelectedBorder = 2.dp
private val TodayBorder = 1.dp
private val GridBorder = 1.dp
private val DayGap = 2.dp
private val SwipeDistance = 48.dp
private val IndicatorWidth = 12.dp
private val DayCellHeight = 44.dp
private val IndicatorHeight = 16.dp
private val LateBarHeight = 4.dp
private val BarHeight = 3.dp
private val BarGap = 1.dp
private val IndicatorStroke = 1.dp

/** The indicators and localized accessibility summary of a day. */
data class OrbitMonthDay(val count: Int, val status: OrbitMonthStatus, val description: String)

enum class OrbitMonthStatus { Open, Late, Done }

/**
 * A month on a panel, laid out like the date picker: its name with the buttons to the month before and after, then its
 * weeks, starting on the day the phone's region starts them. [days] have indicators below their dates.
 * A border distinguishes today and the [selected] date. Past dates are muted.
 * Swiping the panel left or right does what [onNext] and [onPrevious] do. With a [todayLabel] the head shows a
 * button that returns to today, in the accent when [todayHighlighted].
 */
@Composable
fun OrbitMonth(
    month: LocalDate,
    today: LocalDate?,
    selected: LocalDate?,
    days: Map<LocalDate, OrbitMonthDay>,
    onSelect: (LocalDate) -> Unit,
    previousLabel: String,
    onPrevious: () -> Unit,
    nextLabel: String,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
    todayLabel: String? = null,
    todayHighlighted: Boolean = false,
    onToday: () -> Unit = {},
) {
    val language = Locale.current.toLanguageTag()
    val firstDay = firstDayOfWeek(language)
    val first = LocalDate(month.year, month.month, 1)
    // Blank cells before the 1st, so it falls under its weekday.
    val lead = (first.dayOfWeek.isoDayNumber - firstDay.isoDayNumber + DAYS_IN_WEEK) % DAYS_IN_WEEK
    val length = first.daysUntil(first.plus(1, DateTimeUnit.MONTH))
    val cells = List(lead) { null } + List(length) { first.plus(it, DateTimeUnit.DAY) }
    // Three letters in capitals, such as LUN MAR MIÉ, without the locale's trailing dot ("dl.", "lun.").
    val names = weekdayAbbreviations(language).map { it.trimEnd('.').uppercase() }
    val weekdays = List(DAYS_IN_WEEK) { names[(firstDay.isoDayNumber - 1 + it) % DAYS_IN_WEEK] }
    val scheme = MaterialTheme.colorScheme

    val toPrevious by rememberUpdatedState(onPrevious)
    val toNext by rememberUpdatedState(onNext)
    OrbitCard(
        modifier.pointerInput(Unit) {
            // A swipe across the month turns the page, as the arrows do: left for the next month, right for the one before.
            var drag = 0f
            detectHorizontalDragGestures(
                onDragStart = { drag = 0f },
                onDragEnd = {
                    if (drag <= -SwipeDistance.toPx()) toNext() else if (drag >= SwipeDistance.toPx()) toPrevious()
                },
            ) { change, amount ->
                // Taken here, so the destinations around the month do not swipe with it.
                change.consume()
                drag += amount
            }
        },
    ) {
        OrbitMonthSelector(
            formatMonth(first, language), previousLabel, onPrevious, nextLabel, onNext,
            todayLabel = todayLabel.takeIf { today != null },
            todayHighlighted = todayHighlighted,
            onToday = onToday,
        )
        Column(verticalArrangement = Arrangement.spacedBy(OrbitSpacing.xs)) {
            Row {
                for (weekday in weekdays) {
                    Text(
                        weekday,
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            for (week in cells.chunked(DAYS_IN_WEEK)) {
                Row {
                    for (index in 0 until DAYS_IN_WEEK) {
                        val day = week.getOrNull(index)
                        Box(Modifier.weight(1f).padding(horizontal = DayGap), Alignment.Center) {
                            if (day != null) {
                                val past = today != null && day < today
                                Day(day, day == today, past, day == selected, days[day]) { onSelect(day) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Day(
    day: LocalDate,
    today: Boolean,
    past: Boolean,
    selected: Boolean,
    summary: OrbitMonthDay?,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.medium
    val fill = if (selected) OrbitTheme.accent.selected else Color.Transparent
    val ink = if (past) scheme.onSurfaceVariant else scheme.onSurface
    val borderColor = when {
        today -> scheme.secondary
        selected -> scheme.primary
        else -> scheme.onSurfaceVariant.copy(alpha = 0.18f)
    }
    val borderWidth = when {
        selected -> SelectedBorder
        today -> TodayBorder
        else -> GridBorder
    }
    Column(
        Modifier.fillMaxWidth()
            .heightIn(min = DayCellHeight)
            .clip(shape)
            .background(fill)
            .border(borderWidth, borderColor, shape)
            .selectable(selected = selected, onClick = onClick)
            .semantics { if (summary != null) stateDescription = summary.description },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(day.day.toString(), style = MaterialTheme.typography.titleSmall, color = ink)
        Box(Modifier.height(IndicatorHeight), contentAlignment = Alignment.TopCenter) {
            if (summary != null) DayIndicators(summary)
        }
    }
}

@Composable
private fun DayIndicators(summary: OrbitMonthDay) {
    val scheme = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(BarGap)) {
        repeat(summary.count.coerceIn(0, 3)) {
            val bar = Modifier.width(IndicatorWidth)
            Box(
                when (summary.status) {
                    OrbitMonthStatus.Open -> bar.height(BarHeight).background(scheme.secondary, CircleShape)
                    OrbitMonthStatus.Late -> bar.height(LateBarHeight).background(scheme.tertiary, CircleShape)
                    OrbitMonthStatus.Done -> bar.height(BarHeight).border(IndicatorStroke, scheme.onSurfaceVariant, CircleShape)
                },
            )
        }
    }
}
