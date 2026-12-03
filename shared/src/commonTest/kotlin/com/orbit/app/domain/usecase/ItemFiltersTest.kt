package com.orbit.app.domain.usecase

import com.orbit.app.domain.model.Assignment
import com.orbit.app.domain.model.Checklist
import com.orbit.app.domain.model.ChecklistEntry
import com.orbit.app.domain.model.Cost
import com.orbit.app.domain.model.Item
import com.orbit.app.domain.model.ItemModules
import com.orbit.app.domain.model.ItemStatus
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.Test
import kotlin.time.Instant

class ItemFiltersTest {
    private val item = Item("id", "Shared item", null, ItemStatus.Open, "creator", Instant.fromEpochSeconds(0))

    @Test
    fun allIncludesUnassignedAndAnyoneButMineRequiresAnExplicitAssignment() {
        for (assignment in listOf(null, Assignment.Anyone)) {
            val unassigned = item.copy(modules = ItemModules(assignment = assignment))
            assertTrue(ItemFilters().matches(unassigned, null))
            assertFalse(ItemFilters(ItemMemberFilter.Mine).matches(unassigned, "creator"))
            assertFalse(ItemFilters(ItemMemberFilter.Member("creator")).matches(unassigned, "creator"))
        }
        val assigned = item.copy(modules = ItemModules(assignment = Assignment.ToMembers(setOf("ana", "bea"))))
        assertTrue(ItemFilters(ItemMemberFilter.Mine).matches(assigned, "ana"))
        assertFalse(ItemFilters(ItemMemberFilter.Mine).matches(assigned, null))
        assertTrue(ItemFilters(ItemMemberFilter.Member("bea")).matches(assigned, null))
        assertFalse(ItemFilters(ItemMemberFilter.Member("creator")).matches(assigned, "creator"))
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
            assertTrue(ItemFilters(ItemMemberFilter.Member("bea"), kind).matches(combined, "ana"))
            assertFalse(ItemFilters(ItemMemberFilter.Mine, kind).matches(combined, "ana"))
        }
        // A projected occurrence has the stored rotation's current member, not the next one in its order.
        assertTrue(ItemFilters(ItemMemberFilter.Mine, ItemKindFilter.CHORES).matches(combined, "bea"))
        assertFalse(
            ItemFilters(kind = ItemKindFilter.LISTS).matches(
                item.copy(
                    modules = ItemModules(
                        checklist = Checklist(
                            emptyList()
                        )
                    )
                ), "ana"
            )
        )
        assertFalse(ItemFilters(kind = ItemKindFilter.CHORES).matches(item, "ana"))
        assertFalse(ItemFilters(kind = ItemKindFilter.BILLS).matches(item, "ana"))
        assertTrue(
            ItemFilters(kind = ItemKindFilter.BILLS).matches(
                item.copy(
                    modules = ItemModules(
                        cost = Cost(
                            "ana",
                            emptyMap()
                        )
                    )
                ), "ana"
            )
        )
    }
}
