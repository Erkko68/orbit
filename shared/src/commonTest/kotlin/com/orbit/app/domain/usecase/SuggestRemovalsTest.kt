package com.orbit.app.domain.usecase

import com.orbit.app.domain.model.Activity
import com.orbit.app.domain.model.ActivityAction
import com.orbit.app.domain.model.ActivityTarget
import com.orbit.app.domain.model.Checklist
import com.orbit.app.domain.model.ChecklistEntry
import com.orbit.app.domain.model.Item
import com.orbit.app.domain.model.ItemModules
import com.orbit.app.domain.model.ItemStatus
import com.orbit.app.domain.model.Member
import com.orbit.app.domain.model.Role
import com.orbit.app.domain.model.Schedule
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

class SuggestRemovalsTest {
    private val now = Instant.parse("2026-12-14T12:00:00Z")
    private val members = listOf(Member("ana", "Ana", null, Role.OWNER), Member("ben", "Ben", null, Role.MEMBER))
    private val list = ItemModules(checklist = Checklist(listOf(ChecklistEntry("milk", "Milk"))))

    private fun item(
        id: String,
        title: String = id,
        modules: ItemModules = ItemModules(),
        daysOld: Int = 60,
        by: String = "ana",
        status: ItemStatus = ItemStatus.Open,
    ) = Item(id, title, null, status, createdBy = by, createdAt = now - daysOld.days, modules = modules)

    private fun due(date: String) = ItemModules(schedule = Schedule(LocalDate.parse(date)))

    private fun changed(itemId: String, daysAgo: Int, target: ActivityTarget = ActivityTarget.ITEM) =
        Activity("$itemId-$daysAgo", "ana", now - daysAgo.days, ActivityAction.EDIT, target, itemId, itemId)

    private fun suggest(vararg items: Item, history: List<Activity> = emptyList(), userId: String? = "ana") =
        suggestRemovals(items.toList(), history, members, userId, now, TimeZone.UTC).map { it.item.id to it.reason }

    @Test
    fun anOpenItemWeeksPastItsDateIsLongOverdue() {
        val suggested = suggest(
            item("old", modules = due("2026-11-01")),
            item("recent", modules = due("2026-12-01")),
            item("limit", modules = due("2026-11-16")),
            item("future", modules = due("2027-01-10")),
            item("done", modules = due("2026-11-01"), status = ItemStatus.Done("ana", now)),
        )

        assertEquals(listOf("old" to RemovalReason.LongOverdue(LocalDate(2026, 11, 1))), suggested)
    }

    @Test
    fun theEndOfAWindowIsWhatMakesItOverdue() {
        val window = ItemModules(schedule = Schedule(LocalDate(2026, 11, 1), endDate = LocalDate(2026, 12, 20)))

        assertEquals(emptyList(), suggest(item("window", modules = window)))
    }

    @Test
    fun anOverdueItemSomeoneChangedSinceIsStillInUse() {
        val old = item("old", modules = due("2026-11-01"))

        assertEquals(emptyList(), suggest(old, history = listOf(changed("old", daysAgo = 3))))
        // An expense with the same id says nothing about the item.
        assertEquals(1, suggest(old, history = listOf(changed("old", 3, ActivityTarget.EXPENSE))).size)
    }

    @Test
    fun ofTheItemsWithOneTitleAndScheduleTheOneUsedLastStays() {
        val suggested = suggest(
            item("first", "Buy  milk", daysOld = 50),
            item("second", "buy milk ", daysOld = 40),
            item("third", "Buy milk", daysOld = 30),
            history = listOf(changed("first", daysAgo = 1)),
        )

        assertEquals(listOf("second" to RemovalReason.Duplicate, "third" to RemovalReason.Duplicate), suggested)
    }

    @Test
    fun theSameTitleOnAnotherDayIsNotADuplicate() {
        assertEquals(
            emptyList(),
            suggest(item("a", "Dentist", due("2026-12-20")), item("b", "Dentist", due("2027-01-20"))),
        )
    }

    @Test
    fun aDoneItemDoesNotMakeAnOpenOneADuplicate() {
        val done = item("done", "Buy milk", status = ItemStatus.Done("ana", now))

        assertEquals(emptyList(), suggest(done, item("open", "Buy milk")))
    }

    @Test
    fun anUndatedListNobodyChangedForWeeksIsForgotten() {
        val suggested = suggest(
            item("forgotten", modules = list),
            item("ticked", modules = list),
            item("new", modules = list, daysOld = 5),
            item("dated", modules = list.copy(schedule = Schedule(LocalDate(2026, 12, 20)))),
            item("task"),
            history = listOf(changed("ticked", daysAgo = 10)),
        )

        assertEquals(listOf("forgotten" to RemovalReason.ForgottenList), suggested)
    }

    @Test
    fun eachItemIsSuggestedOnceForItsFirstReason() {
        val suggested = suggest(
            item("overdue a", "Pay", due("2026-11-01")),
            item("overdue b", "Pay", due("2026-11-01")),
            item("list a", "Shop", list),
            item("list b", "Shop", list, daysOld = 50),
        )

        assertEquals(
            listOf(
                "overdue a" to RemovalReason.LongOverdue(LocalDate(2026, 11, 1)),
                "overdue b" to RemovalReason.LongOverdue(LocalDate(2026, 11, 1)),
                "list a" to RemovalReason.Duplicate,
                "list b" to RemovalReason.ForgottenList,
            ),
            suggested,
        )
    }

    @Test
    fun onlyWhatTheUserMayDeleteIsSuggested() {
        val items = arrayOf(
            item("hers", modules = due("2026-11-01"), by = "ana"),
            item("his", modules = due("2026-11-01"), by = "ben"),
        )

        assertEquals(listOf("hers", "his"), suggest(*items, userId = "ana").map { it.first })
        assertEquals(listOf("his"), suggest(*items, userId = "ben").map { it.first })
        assertEquals(emptyList(), suggest(*items, userId = null))
    }
}
