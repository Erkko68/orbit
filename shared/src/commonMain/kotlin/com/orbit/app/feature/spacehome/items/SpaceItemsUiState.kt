package com.orbit.app.feature.spacehome.items

import com.orbit.app.domain.model.Recurrence
import com.orbit.app.feature.item.ItemFace
import com.orbit.app.feature.spacehome.ItemFiltersUiState
import com.orbit.app.feature.spacehome.calendar.CalendarMonth
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/** The Tasks destination: what is to do, as a list or on a calendar, under the same filters. */
data class SpaceItemsUiState(
    val archived: Boolean = false,
    /** The items are on a calendar instead of in a list. */
    val onCalendar: Boolean = false,
    val filters: ItemFiltersUiState = ItemFiltersUiState(),
    /** The items have not arrived yet. */
    val loading: Boolean = false,
    /** Loading the items failed. Cleared by a retry. */
    val loadFailed: Boolean = false,
    /** The space's open items that pass [filters]. What is done is in its own screen. */
    val items: List<SpaceItem> = emptyList(),
    /** The space has items at all, done ones included, whatever the [filters]. */
    val hasAny: Boolean = false,
    /** An item whose turns rotate is the user's now, which the tip explains. */
    val rotationTurn: Boolean = false,
    val calendar: CalendarMonth = CalendarMonth(),
    /** The key of the row that is open, one at a time. */
    val openRow: String? = null,
    val today: LocalDate? = null,
    /** Completing an item, or undoing it, failed. Cleared by the next attempt. */
    val failed: Boolean = false,
    /** A write is currently in progress. */
    val submitting: Boolean = false,
    /** What was just marked as done, until its notice goes. */
    val justDone: JustDone? = null,
) {
    /** What is to do by the day it is due, what is late first and what has no day last. */
    val days: List<Pair<LocalDate?, List<SpaceItem>>>
        get() = items.sortedWith(compareBy<SpaceItem, LocalDate?>(nullsLast()) { it.dueDate }.thenBy(nullsFirst()) { it.dueTime })
            .groupBy { it.dueDate }.toList()

    val lateCount: Int get() = items.count { it.isOverdue(today) }

    /** The day a new item starts on: the one picked in the calendar, none from the list. */
    val pickedDay: LocalDate? get() = calendar.selected.takeIf { onCalendar }
}

/** An item just marked as done. One that repeats moved to its next date, which cannot be taken back (ADR 0021). */
data class JustDone(val itemId: String, val canUndo: Boolean)

data class SpaceItem(
    val id: String,
    val title: String,
    val done: Boolean = false,
    val description: String? = null,
    /** Who has it: its assignees, or everyone when it is anyone's. */
    val faces: List<ItemFace> = emptyList(),
    val dueDate: LocalDate? = null,
    val dueTime: LocalTime? = null,
    val recurrence: Recurrence? = null,
    /** Who has it after this time, when its turns rotate. */
    val nextUp: String? = null,
    val checklist: SpaceItemChecklist? = null,
    /** An earlier occurrence of a recurring item, which is open again on its next date: its row only opens it. */
    val completionId: String? = null,
    /** When it was finished: what orders the completed ones, newest first. */
    val doneAt: Instant? = null,
    /** Who finished it. Null when they are no longer a member. */
    val doneBy: String? = null,
    /** The user may complete or reopen it: it is theirs or no one's, or they plan it (ADR 0022). */
    val canDo: Boolean = true,
) {
    val doneTime: LocalTime?
        get() = doneAt?.toLocalDateTime(TimeZone.currentSystemDefault())?.let { LocalTime(it.hour, it.minute) }

    val rowKey: String get() = completionId?.let { "completion-$it" } ?: id

    /** Still to do and its day has passed. */
    fun isOverdue(today: LocalDate?): Boolean = !done && today != null && dueDate != null && dueDate < today
}

/** How far along a list is: the entries [left] to tick, out of [total]. */
data class SpaceItemChecklist(val left: List<String>, val total: Int)
