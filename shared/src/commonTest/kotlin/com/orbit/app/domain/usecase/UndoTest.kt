package com.orbit.app.domain.usecase

import com.orbit.app.domain.model.Activity
import com.orbit.app.domain.model.ActivityAction
import com.orbit.app.domain.model.ActivityTarget
import com.orbit.app.domain.model.Permissions
import com.orbit.app.domain.model.Role
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

class UndoTest {
    private val now = Instant.fromEpochSeconds(1_800_000_000)

    private fun entry(
        id: String = "a1",
        ago: Duration = 5.minutes,
        by: String = "ana",
        action: ActivityAction = ActivityAction.EDIT,
        target: ActivityTarget = ActivityTarget.ITEM,
        targetId: String = "item-1",
        kept: Set<String> = setOf("title"),
        planId: String? = null,
    ) = Activity(id, by, now - ago, action, target, targetId, "Bins", kept, byAssistant = planId != null, planId = planId)

    private fun undo(
        entry: Activity,
        history: List<Activity> = listOf(entry),
        user: String? = "ana",
        role: Role? = Role.MEMBER,
        permissions: Permissions = Permissions(),
    ) = undoOf(entry, history, now, user, role, permissions)

    @Test
    fun aRecentEditThatNothingChangedAfterwardsCanBeUndone() {
        assertEquals(Undo.Available, undo(entry()))
    }

    @Test
    fun offersNothingForAReopening() {
        assertEquals(Undo.NotOffered, undo(entry(action = ActivityAction.REOPEN)))
    }

    @Test
    fun anEntryOlderThanADayOffersNothingAndSaysNothing() {
        assertEquals(Undo.NotOffered, undo(entry(ago = 24.hours + 1.minutes)))
        assertEquals(Undo.Available, undo(entry(ago = 24.hours - 1.minutes)))
    }

    @Test
    fun aLaterEntryOfTheSameTargetBlocksIt() {
        val first = entry("first", ago = 10.minutes)
        val later = entry("later", ago = 5.minutes, by = "ben")

        assertEquals(Undo.Blocked(UndoBlock.CHANGED_SINCE), undo(first, listOf(first, later)))
        assertEquals(Undo.Available, undo(later, listOf(first, later)))
    }

    @Test
    fun aLaterEntryOfAnotherTargetDoesNot() {
        val first = entry("first", ago = 10.minutes)
        val other = entry("other", ago = 5.minutes, targetId = "item-2")
        val expense = entry("expense", ago = 5.minutes, target = ActivityTarget.EXPENSE)

        assertEquals(Undo.Available, undo(first, listOf(first, other, expense)))
    }

    @Test
    fun anUndoIsAnEntryTooSoTheOneItUndidIsNoLongerOffered() {
        val edit = entry("edit", ago = 10.minutes)
        val undone = entry("undone", ago = 1.minutes)

        assertEquals(Undo.Blocked(UndoBlock.CHANGED_SINCE), undo(edit, listOf(edit, undone)))
    }

    @Test
    fun undoingACreationIsADeleteSoOnlyItsCreatorOrAManagerMay() {
        val created = entry(action = ActivityAction.CREATE, by = "ben", kept = emptySet())

        assertEquals(Undo.Blocked(UndoBlock.NOT_ALLOWED), undo(created, user = "ana"))
        assertEquals(Undo.Available, undo(created, user = "ana", role = Role.ADMIN))
        assertEquals(Undo.Available, undo(created, user = "ben"))
    }

    @Test
    fun anEditOfSomeoneElsesMayBeUndoneByAnyMember() {
        assertEquals(Undo.Available, undo(entry(by = "ben"), user = "ana"))
    }

    @Test
    fun withoutPlanningAMemberPutsNoItemBackButStillReopensWhatTheyCompleted() {
        val strict = Permissions(plan = false)
        assertEquals(Undo.Blocked(UndoBlock.NOT_ALLOWED), undo(entry(), permissions = strict))
        assertEquals(Undo.Blocked(UndoBlock.NOT_ALLOWED), undo(entry(action = ActivityAction.DELETE), permissions = strict))
        assertEquals(Undo.Available, undo(entry(action = ActivityAction.COMPLETE, kept = emptySet()), permissions = strict))
        assertEquals(Undo.Available, undo(entry(action = ActivityAction.CREATE, kept = emptySet()), permissions = strict))
        assertEquals(Undo.Available, undo(entry(), role = Role.ADMIN, permissions = strict))
    }

    @Test
    fun withoutExpensesAMemberPutsNoExpenseBack() {
        val expense = entry(target = ActivityTarget.EXPENSE, targetId = "expense-1")
        val strict = Permissions(expenses = false)
        assertEquals(Undo.Blocked(UndoBlock.NOT_ALLOWED), undo(expense, permissions = strict))
        assertEquals(Undo.Available, undo(expense, permissions = Permissions(plan = false)))
        assertEquals(Undo.Available, undo(expense, role = Role.OWNER, permissions = strict))
    }

    @Test
    fun nobodySignedInCannotUndo() {
        assertEquals(Undo.Blocked(UndoBlock.NOT_ALLOWED), undo(entry(), user = null))
    }

    @Test
    fun anEditOrDeleteThatKeptNothingHasNothingToPutBack() {
        assertEquals(Undo.Blocked(UndoBlock.NOTHING_KEPT), undo(entry(kept = emptySet())))
        assertEquals(Undo.Blocked(UndoBlock.NOTHING_KEPT), undo(entry(action = ActivityAction.DELETE, kept = emptySet())))
    }

    @Test
    fun aCompletionAndACreationNeedNoKeptValues() {
        assertEquals(Undo.Available, undo(entry(action = ActivityAction.COMPLETE, kept = emptySet())))
        assertEquals(Undo.Available, undo(entry(action = ActivityAction.CREATE, kept = emptySet())))
    }

    @Test
    fun aPlanCanBeUndoneWhenEveryEntryOfItCan() {
        val a = entry("a", action = ActivityAction.CREATE, targetId = "item-1", planId = "p1", kept = emptySet())
        val b = entry("b", action = ActivityAction.CREATE, targetId = "item-2", planId = "p1", kept = emptySet())

        assertTrue(planUndoable("p1", "space-1", listOf(a, b), now, "ana", Role.MEMBER, Permissions()))
    }

    @Test
    fun aPlanWhoseItemWasChangedSinceCannotBeUndoneHalfway() {
        val a = entry("a", ago = 10.minutes, action = ActivityAction.CREATE, targetId = "item-1", planId = "p1", kept = emptySet())
        val b = entry("b", ago = 10.minutes, action = ActivityAction.CREATE, targetId = "item-2", planId = "p1", kept = emptySet())
        val edited = entry("edited", ago = 1.minutes, targetId = "item-2")

        assertFalse(planUndoable("p1", "space-1", listOf(a, b, edited), now, "ana", Role.MEMBER, Permissions()))
    }

    @Test
    fun aPlanOfOthersNeedsAManagerToDeleteWhatItCreated() {
        val a = entry("a", by = "ben", action = ActivityAction.CREATE, planId = "p1", kept = emptySet())

        assertFalse(planUndoable("p1", "space-1", listOf(a), now, "ana", Role.MEMBER, Permissions()))
        assertTrue(planUndoable("p1", "space-1", listOf(a), now, "ana", Role.ADMIN, Permissions()))
    }

    @Test
    fun aCompletionThatMovedOnToItsNextDateIsNotUndone() {
        assertEquals(Undo.Blocked(UndoBlock.MOVED_ON), undo(entry(action = ActivityAction.COMPLETE, kept = setOf("modules.schedule"))))
        assertEquals(Undo.Available, undo(entry(action = ActivityAction.COMPLETE, kept = emptySet())))
    }

    @Test
    fun aPlanThatCreatedItsSpaceIsNotUndoneWhole() {
        val a = entry("a", action = ActivityAction.CREATE, planId = "space-1", kept = emptySet())

        assertFalse(planUndoable("space-1", "space-1", listOf(a), now, "ana", Role.OWNER, Permissions()))
        assertEquals(Undo.Available, undo(a, role = Role.OWNER))
    }

    @Test
    fun anUnknownPlanIsNotUndoable() {
        assertFalse(planUndoable("nope", "space-1", listOf(entry()), now, "ana", Role.ADMIN, Permissions()))
    }
}
