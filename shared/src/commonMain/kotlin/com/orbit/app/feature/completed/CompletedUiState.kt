package com.orbit.app.feature.completed

import com.orbit.app.feature.spacehome.items.SpaceItem
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/** What was completed in a space, each time a recurring item was included. */
data class CompletedUiState(
    /** The items have not arrived yet. */
    val loading: Boolean = false,
    /** Loading the items failed. Cleared by a retry. */
    val loadFailed: Boolean = false,
    val items: List<SpaceItem> = emptyList(),
    /** The key of the row that is open, one at a time. */
    val openRow: String? = null,
    val today: LocalDate? = null,
    /** Reopening an item failed. Cleared by the next attempt. */
    val failed: Boolean = false,
    /** A reopen write is currently in progress. */
    val submitting: Boolean = false,
) {
    /** By the day they were completed, the most recent first. */
    val days: List<CompletedDay>
        get() = items.filter { it.doneAt != null }.sortedByDescending { it.doneAt }
            .groupBy { requireNotNull(it.doneAt).toLocalDateTime(TimeZone.currentSystemDefault()).date }
            .map { (date, items) -> CompletedDay(date, items) }
}

data class CompletedDay(val date: LocalDate, val items: List<SpaceItem>)
