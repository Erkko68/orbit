package com.orbit.app.feature.spacehome.calendar

import com.orbit.app.feature.spacehome.ItemFiltersUiState
import com.orbit.app.feature.spacehome.items.SpaceItem
import kotlinx.datetime.LocalDate
import orbit.shared.generated.resources.calendar_view_list
import orbit.shared.generated.resources.calendar_view_month
import orbit.shared.generated.resources.ic_event
import orbit.shared.generated.resources.ic_list
import orbit.shared.generated.resources.Res
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource

/** The Calendar destination: a month with the items of the day picked under it, or the agenda as a list by day. */
data class SpaceCalendarUiState(
    val view: CalendarView = CalendarView.MONTH,
    val filters: ItemFiltersUiState = ItemFiltersUiState(),
    /** The items have not arrived yet. */
    val loading: Boolean = false,
    /** Loading the items failed. Cleared by a retry. */
    val loadFailed: Boolean = false,
    val today: LocalDate? = null,
    /** The first day of the month shown. */
    val month: LocalDate? = null,
    val selected: LocalDate? = null,
    /** The days of [month] that have open items. */
    val marked: Set<LocalDate> = emptySet(),
    /** The open items on [selected]. */
    val selectedItems: List<CalendarOccurrence> = emptyList(),
    /** The list: what is overdue, then each day to the end of the week that has something. */
    val overdue: List<CalendarOccurrence> = emptyList(),
    val days: List<CalendarDay> = emptyList(),
    /** Completing an item failed. Cleared by the next attempt. */
    val failed: Boolean = false,
    /** A complete or a move write is in progress. */
    val submitting: Boolean = false,
    /** What was completed on [selected], checked, when that day is in the past. */
    val completed: List<CalendarOccurrence> = emptyList(),
    /** The item whose new day is being picked, in the sheet that moves it. Null while the sheet is closed. */
    val moving: SpaceItem? = null,
) {
    val agendaEmpty: Boolean get() = overdue.isEmpty() && days.isEmpty()

    /** The month and the day shown are not today's: the month offers the way back. */
    val showToday: Boolean
        get() = today != null && month != null &&
                (selected != today || month.year != today.year || month.month != today.month)
}

data class CalendarDay(val date: LocalDate, val items: List<CalendarOccurrence>)

/** A projection has its own row key; navigation still opens the stored item. */
data class CalendarOccurrence(val item: SpaceItem, val date: LocalDate, val canComplete: Boolean) {
    val key: String get() = "${item.id}-$date"
}

/** How Calendar shows the items. */
enum class CalendarView(val label: StringResource, val icon: DrawableResource) {
    MONTH(Res.string.calendar_view_month, Res.drawable.ic_event),
    LIST(Res.string.calendar_view_list, Res.drawable.ic_list),
}
