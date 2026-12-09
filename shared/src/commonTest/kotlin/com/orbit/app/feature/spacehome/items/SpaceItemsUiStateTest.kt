package com.orbit.app.feature.spacehome.items

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlin.test.Test
import kotlin.time.Instant
import kotlin.test.assertEquals

class SpaceItemsUiStateTest {
    // A Wednesday: the week runs to Sunday the 13th.
    private val today = LocalDate(2026, 12, 9)

    private fun item(id: String, due: LocalDate?, time: LocalTime? = null, done: Boolean = false) =
        SpaceItem(id, id, done = done, dueDate = due, dueTime = time)

    @Test
    fun toDoGoesByWhenItIsDueSoonestFirstAndLeavesOutEmptyGroups() {
        val state = SpaceItemsUiState(
            today = today,
            items = listOf(
                item("someday", null),
                item("next month", LocalDate(2027, 1, 4)),
                item("sunday", LocalDate(2026, 12, 13)),
                item("evening", today, LocalTime(18, 0)),
                item("all day", today),
                item("late", LocalDate(2026, 12, 7)),
                item("finished", today, done = true),
            ),
        )

        assertEquals(
            listOf(
                DueWhen.OVERDUE to listOf("late"),
                DueWhen.TODAY to listOf("all day", "evening"),
                DueWhen.THIS_WEEK to listOf("sunday"),
                DueWhen.LATER to listOf("next month"),
                DueWhen.NO_DATE to listOf("someday"),
            ),
            state.todoGroups.map { group -> group.due to group.items.map { it.id } },
        )
    }

    @Test
    fun withNothingDatedEverythingIsUndated() {
        val state = SpaceItemsUiState(today = today, items = listOf(item("a", null), item("b", null)))

        assertEquals(listOf(DueWhen.NO_DATE), state.todoGroups.map { it.due })
    }

    @Test
    fun doneListsTheMostRecentlyFinishedFirst() {
        fun finished(id: String, at: Long) = SpaceItem(id, id, done = true, doneAt = Instant.fromEpochSeconds(at))
        val state = SpaceItemsUiState(
            items = listOf(finished("monday", 100), finished("wednesday", 300), finished("tuesday", 200)),
        )

        assertEquals(listOf("wednesday", "tuesday", "monday"), state.done.map { it.id })
    }
}
