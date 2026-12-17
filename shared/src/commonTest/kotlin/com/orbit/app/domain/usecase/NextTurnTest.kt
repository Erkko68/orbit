package com.orbit.app.domain.usecase

import com.orbit.app.domain.model.Assignment
import com.orbit.app.domain.model.Completion
import com.orbit.app.domain.model.Effort
import com.orbit.app.domain.model.Item
import com.orbit.app.domain.model.ItemModules
import com.orbit.app.domain.model.ItemStatus
import com.orbit.app.domain.model.Member
import com.orbit.app.domain.model.Role
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

class NextTurnTest {
    private val day = LocalDate(2026, 11, 20)

    private fun member(id: String, awayFrom: LocalDate? = null, awayUntil: LocalDate? = null) =
        Member(id, id, photoUrl = null, role = Role.MEMBER, awayFrom = awayFrom, awayUntil = awayUntil)

    private fun everyone(vararg ids: String) = ids.map { member(it) }

    private fun rotation(current: String, vararg order: String) = Assignment.Rotation(order.toList(), current)

    @Test
    fun theTurnGoesToTheNextMemberInTheOrder() {
        val members = everyone("ana", "ben", "cy")
        assertEquals("ben", nextTurn(rotation("ana", "ana", "ben", "cy"), members, day))
        assertEquals("cy", nextTurn(rotation("ben", "ana", "ben", "cy"), members, day))
    }

    @Test
    fun theLastMemberPassesItBackToTheFirst() {
        assertEquals("ana", nextTurn(rotation("cy", "ana", "ben", "cy"), everyone("ana", "ben", "cy"), day))
    }

    @Test
    fun theOrderIsTheRotationsOwnAndNotTheMembersList() {
        val members = everyone("ana", "ben", "cy")
        assertEquals("ana", nextTurn(rotation("ben", "cy", "ben", "ana"), members, day))
    }

    @Test
    fun aMemberAwayOnTheDayIsSkipped() {
        val members = listOf(member("ana"), member("ben", day, day), member("cy"))
        assertEquals("cy", nextTurn(rotation("ana", "ana", "ben", "cy"), members, day))
    }

    @Test
    fun anAwayPeriodCountsOnItsFirstAndLastDayAndNotOutsideIt() {
        val period = member("ben", LocalDate(2026, 11, 20), LocalDate(2026, 11, 22))
        val order = rotation("ana", "ana", "ben", "cy")
        val members = listOf(member("ana"), period, member("cy"))
        assertEquals("cy", nextTurn(order, members, LocalDate(2026, 11, 20)))
        assertEquals("cy", nextTurn(order, members, LocalDate(2026, 11, 22)))
        assertEquals("ben", nextTurn(order, members, LocalDate(2026, 11, 19)))
        assertEquals("ben", nextTurn(order, members, LocalDate(2026, 11, 23)))
    }

    @Test
    fun severalMembersAwayAreAllSkipped() {
        val members = listOf(member("ana"), member("ben", day, day), member("cy", day, day), member("di"))
        assertEquals("di", nextTurn(rotation("ana", "ana", "ben", "cy", "di"), members, day))
    }

    @Test
    fun whenEveryoneElseIsAwayTheCurrentMemberKeepsIt() {
        val members = listOf(member("ana"), member("ben", day, day), member("cy", day, day))
        assertEquals("ana", nextTurn(rotation("ana", "ana", "ben", "cy"), members, day))
    }

    @Test
    fun whenEveryoneIsAwayTheCurrentMemberKeepsIt() {
        val members = listOf(member("ana", day, day), member("ben", day, day))
        assertEquals("ana", nextTurn(rotation("ana", "ana", "ben"), members, day))
    }

    @Test
    fun aMemberWhoLeftIsSkipped() {
        val members = everyone("ana", "cy")
        assertEquals("cy", nextTurn(rotation("ana", "ana", "ben", "cy"), members, day))
    }

    @Test
    fun whenTheCurrentMemberLeftTheNextInTheOrderTakesOver() {
        val members = everyone("ana", "cy")
        assertEquals("cy", nextTurn(rotation("ben", "ana", "ben", "cy"), members, day))
    }

    @Test
    fun whenTheCurrentMemberLeftAndEveryoneIsAwayTheNextInTheOrderStillTakesOver() {
        val members = listOf(member("ana", day, day), member("cy", day, day))
        assertEquals("cy", nextTurn(rotation("ben", "ana", "ben", "cy"), members, day))
    }

    @Test
    fun withNobodyLeftNothingChanges() {
        assertEquals("ana", nextTurn(rotation("ana", "ana", "ben"), emptyList(), day))
    }

    @Test
    fun aCurrentMemberOutsideTheOrderStartsItFromTheFirst() {
        assertEquals("ana", nextTurn(rotation("zoe", "ana", "ben"), everyone("ana", "ben", "zoe"), day))
    }

    @Test
    fun aMemberFarBehindGetsTwoTurnsInARow() {
        val now = Instant.parse("2026-11-20T12:00:00Z")
        val members = everyone("ana", "ben", "cy")
        val order = rotation("ana", "ana", "cy", "ben").copy(fair = true)
        val completions = listOf(
            Completion("1", "task", "ana", now, effortMinutes = 5),
            Completion("2", "task", "cy", now, effortMinutes = 5),
        )
        fun shares(history: List<Completion>) = turnLoad(calculateFairness(history, members.map { it.userId }, now), emptyList(), "task")

        assertEquals("ben", nextTurn(order, members, day, shares(completions)))
        val benCompleted = completions + Completion("3", "task", "ben", now, effortMinutes = 2)
        assertEquals("ben", nextTurn(order.copy(current = "ben"), members, day, shares(benCompleted)))
        val benCaughtUp = benCompleted + Completion("4", "task", "ben", now, effortMinutes = 3)
        assertEquals("ana", nextTurn(order.copy(current = "ben"), members, day, shares(benCaughtUp)))
    }

    @Test
    fun tiedSharesFollowTheCyclicOrderEvenWithNoHistory() {
        val members = everyone("ana", "ben", "cy")
        val order = rotation("cy", "ana", "cy", "ben").copy(fair = true)
        val tied = members.associate { it.userId to 3L }
        assertEquals("ben", nextTurn(order, members, day, tied))
        assertEquals("ben", nextTurn(order, members, day))
    }

    @Test
    fun lowEffortMembersWhoAreAwayOrLeftAreSkipped() {
        val members = listOf(member("ana"), member("ben", day, day), member("cy"))
        val order = rotation("ana", "ana", "ben", "former", "cy").copy(fair = true)
        val shares = mapOf("ana" to 5L, "cy" to 1L)
        assertEquals("cy", nextTurn(order, members, day, shares))
        assertEquals("ben", nextTurn(order, members, LocalDate(2026, 11, 21), shares))
    }

    @Test
    fun decliningPassesEvenIfTheCurrentMemberHasTheLeastEffort() {
        val members = everyone("ana", "ben", "cy")
        val order = rotation("ana", "ana", "ben", "cy").copy(fair = true)
        val shares = mapOf("ben" to 5L, "cy" to 1L)
        assertEquals("cy", nextTurn(order, members, day, shares, declining = true))
        assertEquals("ana", nextTurn(order, everyone("ana"), day, shares, declining = true))
    }

    @Test
    fun everyMemberGetsATurnBeforeAnyoneGetsASecond() {
        val members = everyone("ana", "ben", "cy")
        var turn = rotation("ana", "ana", "ben", "cy")
        val seen = List(6) {
            nextTurn(turn, members, day).also { turn = turn.copy(current = it) }
        }
        assertEquals(listOf("ben", "cy", "ana", "ben", "cy", "ana"), seen)
    }

    private fun item(id: String, assignment: Assignment?, points: Int?, status: ItemStatus = ItemStatus.Open) = Item(
        id, id, null, status, "ana", Instant.parse("2026-11-01T00:00:00Z"),
        ItemModules(assignment = assignment, effort = points?.let(::Effort)),
    )

    @Test
    fun theLoadAddsTheEffortOfOpenItemsHeldAloneToWhatWasDone() {
        val done = Instant.parse("2026-11-20T00:00:00Z")
        val shares = listOf(EffortShare("ana", 4, 4, 3))
        val items = listOf(
            item("dishes", rotation("ben", "ana", "ben"), 2),
            item("bins", Assignment.ToMembers(setOf("ben")), 3),
            item("deciding", rotation("cy", "ana", "cy"), 5),
            item("shared", Assignment.ToMembers(setOf("ana", "cy")), 5),
            item("anyone", Assignment.Anyone, 5),
            item("no effort", Assignment.ToMembers(setOf("cy")), null),
            item("finished", Assignment.ToMembers(setOf("cy")), 5, ItemStatus.Done("cy", done)),
        )
        assertEquals(mapOf("ana" to 4L, "ben" to 5L), turnLoad(shares, items, "deciding"))
    }

    @Test
    fun fairItemsPassedOnTheSameDaySpreadInsteadOfPilingOnTheLeastBusy() {
        val members = everyone("ana", "ben", "cy")
        val shares = listOf(EffortShare("ana", 6, 6, 3))
        val chores = listOf("dishes", "bins", "floor").map { item(it, rotation("ana", "ana", "ben", "cy").copy(fair = true), 2) }
        var held = chores
        val turns = chores.map { chore ->
            val turn = nextTurn(chore.modules.assignment as Assignment.Rotation, members, day, turnLoad(shares, held, chore.id))
            held = held.map { if (it.id == chore.id) item(it.id, rotation(turn, "ana", "ben", "cy"), 2) else it }
            turn
        }
        assertEquals(listOf("ben", "cy", "ben"), turns)
    }

    @Test
    fun onlyAFairRotationOnAnItemWithEffortTakesTurnsByEffort() {
        val fair = rotation("ana", "ana", "ben").copy(fair = true)
        assertEquals(true, ItemModules(assignment = fair, effort = Effort(1)).fairTurns)
        assertEquals(false, ItemModules(assignment = fair).fairTurns)
        assertEquals(false, ItemModules(assignment = fair.copy(fair = false), effort = Effort(1)).fairTurns)
    }
}
