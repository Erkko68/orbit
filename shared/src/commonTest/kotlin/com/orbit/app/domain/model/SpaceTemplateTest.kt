package com.orbit.app.domain.model

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SpaceTemplateTest {
    private val today = LocalDate(2026, 11, 30)
    private val owner = "owner"

    private fun plan(template: SpaceTemplate) = template.plan(today) { "text-${it.name}" }

    @Test
    fun everyTemplatePassesTheChecksOfAnItemForANewSpaceWithOnlyItsOwner() {
        for (template in SpaceTemplate.entries) {
            val plan = plan(template)
            assertTrue(plan.items.isNotEmpty(), "$template has items")
            for (item in plan.items) {
                assertEquals(emptyList(), validateItem(item.title, item.modules, listOf(owner)), "$template: ${item.title}")
            }
        }
    }

    @Test
    fun everyTemplateProposesANewSpaceWithAnAccentOfTheScale() {
        for (template in SpaceTemplate.entries) {
            val space = assertNotNull(plan(template).space)
            assertEquals("text-${template.title.name}", space.name)
            assertTrue(space.accent in 0 until SPACE_ACCENT_COUNT, "$template accent")
        }
        assertEquals(SpaceTemplate.entries.size, SpaceTemplate.entries.map { it.accent }.distinct().size)
    }

    @Test
    fun titlesAndEntriesComeFromTheTextAndAreNeverBlank() {
        for (template in SpaceTemplate.entries) {
            for (item in plan(template).items) {
                assertTrue(item.title.startsWith("text-"), item.title)
                for (entry in item.modules.checklist?.entries.orEmpty()) assertTrue(entry.text.startsWith("text-"))
            }
        }
    }

    @Test
    fun noTemplateNamesAMemberRotatesOrPutsAnAmountOnABill() {
        for (template in SpaceTemplate.entries) {
            for (item in plan(template).items) {
                val assignment = item.modules.assignment
                assertTrue(assignment == null || assignment == Assignment.Anyone, "${item.title} assigns by name")
                assertNull(item.modules.cost, "${item.title} has an amount")
            }
        }
    }

    @Test
    fun recurringItemsStartOnTheirFirstDayOnOrAfterToday() {
        val flat = plan(SpaceTemplate.FLAT).items.associateBy { it.title }
        // 2026-11-30 is a Monday: the bins are today, the bathroom on Saturday, the rent on the 1st of December.
        assertEquals(LocalDate(2026, 11, 30), flat.getValue("text-TAKE_OUT_BINS").modules.schedule?.date)
        assertEquals(LocalDate(2026, 12, 5), flat.getValue("text-CLEAN_BATHROOM").modules.schedule?.date)
        assertEquals(LocalDate(2026, 12, 1), flat.getValue("text-PAY_RENT").modules.schedule?.date)
        for (template in SpaceTemplate.entries) {
            for (item in plan(template).items) {
                val schedule = item.modules.schedule ?: continue
                assertTrue(schedule.date >= today, "${item.title} starts before today")
            }
        }
    }

    @Test
    fun theTripsOneOffItemsFallAWeekAndTwoWeeksAhead() {
        val trip = plan(SpaceTemplate.TRIP).items.associateBy { it.title }
        assertEquals(LocalDate(2026, 12, 7), trip.getValue("text-BOOK_STAY").modules.schedule?.date)
        assertNull(trip.getValue("text-BOOK_STAY").modules.recurrence)
        assertEquals(LocalDate(2026, 12, 14), trip.getValue("text-PLAN_ACTIVITIES").modules.schedule?.date)
    }

    @Test
    fun checklistEntriesKeepTheirOrderWithDistinctIds() {
        val packing = plan(SpaceTemplate.TRIP).items.single { it.title == "text-PACKING_LIST" }
        val entries = assertNotNull(packing.modules.checklist).entries
        assertEquals(listOf("text-PASSPORT", "text-CHARGER", "text-SUNSCREEN"), entries.map { it.text })
        assertEquals(entries.size, entries.map { it.id }.distinct().size)
        assertEquals(listOf(0, 1, 2), entries.map { it.order })
    }

    @Test
    fun theTeamMeetingHasATimeAndTheBacklogRunsEveryOtherWeek() {
        val team = plan(SpaceTemplate.TEAM).items.associateBy { it.title }
        assertEquals(10, team.getValue("text-TEAM_MEETING").modules.schedule?.time?.hour)
        assertEquals(2, team.getValue("text-REVIEW_BACKLOG").modules.recurrence?.every)
    }
}
