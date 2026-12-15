package com.orbit.app.domain.usecase

import com.orbit.app.domain.model.Assignment
import com.orbit.app.domain.model.Checklist
import com.orbit.app.domain.model.ChecklistEntry
import com.orbit.app.domain.model.Cost
import com.orbit.app.domain.model.Item
import com.orbit.app.domain.model.ItemModules
import com.orbit.app.domain.model.ItemStatus
import com.orbit.app.domain.model.Schedule
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.Test
import kotlin.time.Instant
import kotlinx.datetime.LocalDate

class ItemFiltersTest {
    private val today = LocalDate(2026, 12, 15)
    private val item = Item("id", "Shared item", null, ItemStatus.Open, "creator", Instant.fromEpochSeconds(0))

    @Test
    fun allIncludesUnassignedAndAnyoneButMineRequiresAnExplicitAssignment() {
        for (assignment in listOf(null, Assignment.Anyone)) {
            val unassigned = item.copy(modules = ItemModules(assignment = assignment))
            assertTrue(ItemFilters().matches(unassigned, null, today))
            assertFalse(ItemFilters(MemberFilter.Mine).matches(unassigned, "creator", today))
            assertFalse(ItemFilters(MemberFilter.Member("creator")).matches(unassigned, "creator", today))
        }
        val assigned = item.copy(modules = ItemModules(assignment = Assignment.ToMembers(setOf("ana", "bea"))))
        assertTrue(ItemFilters(MemberFilter.Mine).matches(assigned, "ana", today))
        assertFalse(ItemFilters(MemberFilter.Mine).matches(assigned, null, today))
        assertTrue(ItemFilters(MemberFilter.Member("bea")).matches(assigned, null, today))
        assertFalse(ItemFilters(MemberFilter.Member("creator")).matches(assigned, "creator", today))
    }

    @Test
    fun kindsUseModulesAndCanOverlapWhilePersonAndKindIntersect() {
        val combined = item.copy(
            modules = ItemModules(
                assignment = Assignment.Rotation(listOf("ana", "bea"), "bea"),
                checklist = Checklist(listOf(ChecklistEntry("milk", "Milk"))),
                cost = Cost("ana", mapOf("ana" to 100L)),
            )
        )
        for (kind in ItemKindFilter.entries) {
            assertTrue(ItemFilters(MemberFilter.Member("bea"), kind).matches(combined, "ana", today))
            assertFalse(ItemFilters(MemberFilter.Mine, kind).matches(combined, "ana", today))
        }
        // A projected occurrence has the stored rotation's current member, not the next one in its order.
        assertTrue(ItemFilters(MemberFilter.Mine, ItemKindFilter.CHORES).matches(combined, "bea", today))
        assertFalse(
            ItemFilters(kind = ItemKindFilter.LISTS).matches(
                item.copy(
                    modules = ItemModules(
                        checklist = Checklist(
                            emptyList()
                        )
                    )
                ), "ana", today
            )
        )
        assertFalse(ItemFilters(kind = ItemKindFilter.CHORES).matches(item, "ana", today))
        assertFalse(ItemFilters(kind = ItemKindFilter.BILLS).matches(item, "ana", today))
        assertTrue(
            ItemFilters(kind = ItemKindFilter.BILLS).matches(
                item.copy(
                    modules = ItemModules(
                        cost = Cost(
                            "ana",
                            emptyMap()
                        )
                    )
                ), "ana", today
            )
        )
    }

    @Test
    fun aRangeKeepsWhatIsDueByItsEndLateIncludedAndNothingUndated() {
        fun due(date: LocalDate?) = item.copy(modules = ItemModules(schedule = date?.let { Schedule(it) }))
        val week = ItemFilters(range = DateRange.WEEK)
        assertTrue(week.matches(due(LocalDate(2026, 12, 1)), null, today))
        assertTrue(week.matches(due(LocalDate(2026, 12, 20)), null, today))
        assertFalse(week.matches(due(LocalDate(2026, 12, 21)), null, today))
        assertFalse(week.matches(due(null), null, today))
        assertTrue(ItemFilters().matches(due(null), null, today))
    }
}
