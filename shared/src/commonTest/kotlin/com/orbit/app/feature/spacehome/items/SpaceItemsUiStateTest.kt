package com.orbit.app.feature.spacehome.items

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals

class SpaceItemsUiStateTest {
    private val today = LocalDate(2026, 12, 9)

    private fun item(id: String, due: LocalDate?, time: LocalTime? = null) =
        SpaceItem(id, id, dueDate = due, dueTime = time)

    @Test
    fun goesByDayLateFirstAndWhatHasNoDayLast() {
        val state = SpaceItemsUiState(
            today = today,
            items = listOf(
                item("someday", null),
                item("sunday", LocalDate(2026, 12, 13)),
                item("evening", today, LocalTime(18, 0)),
                item("all day", today),
                item("late", LocalDate(2026, 12, 7)),
            ),
        )

        assertEquals(
            listOf(
                LocalDate(2026, 12, 7) to listOf("late"),
                today to listOf("all day", "evening"),
                LocalDate(2026, 12, 13) to listOf("sunday"),
                null to listOf("someday"),
            ),
            state.days.map { (day, items) -> day to items.map { it.id } },
        )
        assertEquals(1, state.lateCount)
    }
}
