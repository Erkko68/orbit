package com.orbit.app.feature.spacehome.calendar

import com.orbit.app.domain.model.Completion
import com.orbit.app.domain.model.Assignment
import com.orbit.app.domain.model.ItemStatus
import com.orbit.app.domain.model.Role
import com.orbit.app.domain.model.Permissions
import com.orbit.app.domain.model.Member
import com.orbit.app.domain.model.ItemModules
import com.orbit.app.domain.model.NewItem
import com.orbit.app.domain.model.Recurrence
import com.orbit.app.domain.model.Schedule
import com.orbit.app.domain.model.endOfWeek
import com.orbit.app.testing.ControlledItemRepository
import com.orbit.app.testing.FailingItemRepository
import com.orbit.app.testing.InMemoryAuthRepository
import com.orbit.app.testing.InMemoryItemRepository
import com.orbit.app.testing.InMemorySpaceRepository
import com.orbit.app.testing.PastCompletionsItemRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.todayIn
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock

@OptIn(ExperimentalCoroutinesApi::class)
class SpaceCalendarViewModelTest {
    private val auth = InMemoryAuthRepository()
    private val spaces = InMemorySpaceRepository(auth)
    private val items = InMemoryItemRepository(auth)
    private val today = Clock.System.todayIn(TimeZone.currentSystemDefault())
    private val firstOfMonth = LocalDate(today.year, today.month, 1)

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private suspend fun space(): String {
        auth.signIn("ana@orbit.app", "secret")
        return spaces.createSpace("Flat 4B", accent = 0)
    }

    private suspend fun dated(spaceId: String, title: String, date: LocalDate, endDate: LocalDate? = null) =
        items.create(spaceId, NewItem(title, modules = ItemModules(schedule = Schedule(date, endDate = endDate))))

    private suspend fun recurring(spaceId: String, title: String, date: LocalDate, recurrence: Recurrence) =
        items.create(spaceId, NewItem(title, modules = ItemModules(schedule = Schedule(date), recurrence = recurrence)))

    private fun TestScope.watch(viewModel: SpaceCalendarViewModel) =
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

    @Test
    fun opensOnTheMonthWithTodayPickedAndItsDaysMarked() = runTest {
        val id = space()
        dated(id, "Bins", today)
        dated(id, "Trip", firstOfMonth, endDate = firstOfMonth.plus(1, DateTimeUnit.DAY))
        items.create(id, NewItem("Undated"))
        val viewModel = SpaceCalendarViewModel(id, items, spaces, auth)
        watch(viewModel)

        val state = viewModel.uiState.first { !it.loading }
        assertEquals(CalendarView.MONTH, state.view)
        assertEquals(firstOfMonth, state.month)
        assertEquals(today, state.selected)
        assertEquals(setOf(today, firstOfMonth, firstOfMonth.plus(1, DateTimeUnit.DAY)), state.marked)
        assertTrue("Bins" in state.selectedItems.map { it.item.title })
    }

    @Test
    fun pickingADayListsWhatFallsOnIt() = runTest {
        val id = space()
        val later = today.plus(40, DateTimeUnit.DAY)
        dated(id, "Dentist", later)
        val viewModel = SpaceCalendarViewModel(id, items, spaces, auth)
        watch(viewModel)

        // The month is loaded one at a time: the day is marked once its month shows.
        while (viewModel.uiState.value.month != LocalDate(later.year, later.month, 1)) viewModel.nextMonth()
        assertTrue(later in viewModel.uiState.value.marked)

        viewModel.selectDay(later)
        assertEquals(listOf("Dentist"), viewModel.uiState.value.selectedItems.map { it.item.title })
    }

    @Test
    fun recurringItemsMarkAndAppearOnEveryOccurrenceInTheMonth() = runTest {
        val id = space()
        val first = LocalDate(today.year, today.month, 1)
        recurring(id, "Bins", first, Recurrence.Days(7))
        val viewModel = SpaceCalendarViewModel(id, items, spaces, auth)
        watch(viewModel)

        val expected = generateSequence(first) { it.plus(7, DateTimeUnit.DAY) }
            .takeWhile { it.month == first.month }
            .toList()
        val state = viewModel.uiState.first { !it.loading }
        assertEquals(expected.toSet(), state.marked)

        viewModel.selectDay(expected.last())
        assertEquals(listOf("Bins"), viewModel.uiState.value.selectedItems.map { it.item.title })
    }

    @Test
    fun changingTheMonthPicksItsFirstDayOrToday() = runTest {
        val viewModel = SpaceCalendarViewModel(space(), items, spaces, auth)
        watch(viewModel)

        viewModel.nextMonth()
        val next = firstOfMonth.plus(1, DateTimeUnit.MONTH)
        assertEquals(next, viewModel.uiState.value.month)
        assertEquals(next, viewModel.uiState.value.selected)

        viewModel.previousMonth()
        assertEquals(today, viewModel.uiState.value.selected)
        viewModel.previousMonth()
        assertEquals(firstOfMonth.minus(1, DateTimeUnit.MONTH), viewModel.uiState.value.selected)
    }

    @Test
    fun theListGoesByDayOverdueFirst() = runTest {
        val id = space()
        dated(id, "Late", today.minus(3, DateTimeUnit.DAY))
        dated(id, "Now", today)
        val viewModel = SpaceCalendarViewModel(id, items, spaces, auth)
        watch(viewModel)

        viewModel.selectView(CalendarView.LIST)

        val state = viewModel.uiState.value
        assertEquals(CalendarView.LIST, state.view)
        assertEquals(listOf("Late"), state.overdue.map { it.item.title })
        assertEquals(
            listOf(today to listOf("Now")),
            state.days.map { day -> day.date to day.items.map { it.item.title } })
        assertFalse(state.agendaEmpty)
    }

    @Test
    fun completingAnItemTakesItOffTheCalendar() = runTest {
        val id = space()
        dated(id, "Bins", today)
        val viewModel = SpaceCalendarViewModel(id, items, spaces, auth)
        watch(viewModel)
        val bins = viewModel.uiState.first { it.selectedItems.isNotEmpty() }.selectedItems.single().key

        viewModel.complete(bins)

        val state = viewModel.uiState.first { it.selectedItems.isEmpty() }
        assertTrue(state.marked.isEmpty())
        assertFalse(state.failed)
    }

    @Test
    fun aFailedCompleteIsFlagged() = runTest {
        val id = space()
        dated(id, "Bins", today)
        val stored = items.observeItems(id).first()
        val viewModel = SpaceCalendarViewModel(id, FailingItemRepository(items = stored), spaces, auth)
        watch(viewModel)

        viewModel.complete(viewModel.uiState.value.selectedItems.single().key)

        assertTrue(viewModel.uiState.value.failed)
        assertFalse(viewModel.uiState.value.submitting)
    }

    @Test
    fun aFutureProjectionCannotCompleteTheStoredOccurrence() = runTest {
        val id = space()
        recurring(id, "Bins", today, Recurrence.Days(1))
        val controlled = ControlledItemRepository(items)
        val viewModel = SpaceCalendarViewModel(id, controlled, spaces, auth)
        watch(viewModel)
        val tomorrow = today.plus(1, DateTimeUnit.DAY)
        if (tomorrow.month != today.month) viewModel.nextMonth()
        viewModel.selectDay(tomorrow)
        val projected = viewModel.uiState.value.selectedItems.single()
        assertFalse(projected.canComplete)
        viewModel.complete(projected.key)
        assertTrue(controlled.writes.isEmpty())
        assertEquals(today, items.observeItems(id).first().single().modules.schedule?.date)
    }

    @Test
    fun completingTheStoredOccurrenceAdvancesItsProjectionAndRejectsTheOldKey() = runTest {
        val id = space()
        recurring(id, "Bins", today, Recurrence.Days(1))
        val controlled = ControlledItemRepository(items)
        val viewModel = SpaceCalendarViewModel(id, controlled, spaces, auth)
        watch(viewModel)
        val stored = viewModel.uiState.value.selectedItems.single()
        assertTrue(stored.canComplete)
        viewModel.complete(stored.key)
        assertEquals(today.plus(1, DateTimeUnit.DAY), items.observeItems(id).first().single().modules.schedule?.date)
        viewModel.complete(stored.key)
        assertEquals(listOf("complete"), controlled.writes)
    }

    @Test
    fun agendaKeepsStoredOverdueItemsOnceAndProjectsTheRestOfTheWeek() = runTest {
        val id = space()
        val past = today.minus(3, DateTimeUnit.DAY)
        dated(id, "Late", past)
        recurring(id, "Bins", past, Recurrence.Days(1))
        val viewModel = SpaceCalendarViewModel(id, items, spaces, auth)
        watch(viewModel)
        val state = viewModel.uiState.value
        assertEquals(setOf("Late", "Bins"), state.overdue.map { it.item.title }.toSet())
        assertTrue(state.overdue.all { it.canComplete })
        assertEquals(
            (endOfWeek(today).toEpochDays() - today.toEpochDays() + 1).toInt(),
            state.days.size
        )
        assertTrue(state.days.flatMap { it.items }.all { !it.canComplete })
    }

    @Test
    fun overlappingWindowsHaveDifferentKeysAndOnlyTheStoredOneCanComplete() = runTest {
        val id = space()
        items.create(
            id, NewItem(
                "Trip", modules = ItemModules(
                    schedule = Schedule(today, endDate = today.plus(3, DateTimeUnit.DAY)),
                    recurrence = Recurrence.Days(1)
                )
            )
        )
        val viewModel = SpaceCalendarViewModel(id, items, spaces, auth)
        watch(viewModel)
        val tomorrow = today.plus(1, DateTimeUnit.DAY)
        if (tomorrow.month != today.month) viewModel.nextMonth()
        viewModel.selectDay(tomorrow)
        val rows = viewModel.uiState.value.selectedItems
        assertEquals(2, rows.size)
        assertEquals(2, rows.map { it.key }.distinct().size)
        assertEquals(listOf(true, false), rows.map { it.canComplete })
    }

    @Test
    fun aFailedReadBeforeCompletionDoesNotWrite() = runTest {
        val id = space()
        recurring(id, "Bins", today, Recurrence.Days(1))
        val controlled = ControlledItemRepository(items)
        val viewModel = SpaceCalendarViewModel(id, controlled, spaces, auth)
        watch(viewModel)
        val key = viewModel.uiState.value.selectedItems.single().key
        controlled.beforeRead = { error("Read failed") }
        viewModel.complete(key)
        assertTrue(viewModel.uiState.value.failed)
        assertFalse(viewModel.uiState.value.submitting)
        assertTrue(controlled.writes.isEmpty())
    }

    @Test
    fun repeatedTapsWhileACompletionIsPendingWriteOnlyOnce() = runTest {
        val id = space()
        recurring(id, "Bins", today, Recurrence.Days(1))
        val release = kotlinx.coroutines.CompletableDeferred<Unit>()
        val controlled = ControlledItemRepository(items).apply { beforeWrite = { release.await() } }
        val vm = SpaceCalendarViewModel(id, controlled, spaces, auth)
        watch(vm)
        val key = vm.uiState.value.selectedItems.single().key
        vm.complete(key)
        assertTrue(vm.uiState.value.submitting)
        vm.complete(key)
        assertEquals(listOf("complete"), controlled.writes)
        release.complete(Unit)
        assertFalse(vm.uiState.value.submitting)
    }

    @Test
    fun completionRechecksTheOccurrenceAfterTheRowWasDrawn() = runTest {
        val id = space()
        recurring(id, "Bins", today, Recurrence.Days(1))
        val controlled = ControlledItemRepository(items)
        val viewModel = SpaceCalendarViewModel(id, controlled, spaces, auth)
        watch(viewModel)
        val row = viewModel.uiState.value.selectedItems.single()
        controlled.beforeRead = {
            items.complete(id, row.item.id, Schedule(today.plus(1, DateTimeUnit.DAY)))
        }
        viewModel.complete(row.key)
        assertTrue(controlled.writes.isEmpty())
        assertFalse(viewModel.uiState.value.failed)
    }

    @Test
    fun saysWhenTheItemsFailToLoadAndLoadsThemOnRetry() = runTest {
        val id = space()
        dated(id, "Bins", today)
        val controlled = ControlledItemRepository(items).apply { beforeRead = { error("Could not reach the server") } }
        val viewModel = SpaceCalendarViewModel(id, controlled, spaces, auth)
        watch(viewModel)
        assertTrue(viewModel.uiState.value.loadFailed)

        controlled.beforeRead = {}
        viewModel.retry()

        assertFalse(viewModel.uiState.value.loadFailed)
        assertEquals(listOf("Bins"), viewModel.uiState.value.selectedItems.map { it.item.title })
    }

    @Test
    fun todayBringsBackTheCurrentMonthAndDay() = runTest {
        val viewModel = SpaceCalendarViewModel(space(), items, spaces, auth)
        watch(viewModel)
        assertFalse(viewModel.uiState.value.showToday)

        viewModel.nextMonth()
        viewModel.nextMonth()
        assertTrue(viewModel.uiState.value.showToday)

        viewModel.goToToday()

        assertEquals(firstOfMonth, viewModel.uiState.value.month)
        assertEquals(today, viewModel.uiState.value.selected)
        assertFalse(viewModel.uiState.value.showToday)
    }

    @Test
    fun anotherDayOfTheCurrentMonthAlsoOffersToday() = runTest {
        val viewModel = SpaceCalendarViewModel(space(), items, spaces, auth)
        watch(viewModel)

        viewModel.selectDay(firstOfMonth.takeIf { it != today } ?: firstOfMonth.plus(1, DateTimeUnit.DAY))

        assertTrue(viewModel.uiState.value.showToday)
        viewModel.goToToday()
        assertFalse(viewModel.uiState.value.showToday)
    }

    private suspend fun scheduleOf(spaceId: String) = items.observeItems(spaceId).first().single().modules.schedule

    @Test
    fun aMemberWhoDoesNotPlanNeitherMovesNorCompletesSomeoneElsesItem() = runTest {
        val id = space()
        spaces.addMember(id, Member("cy@orbit.app", "Cy", photoUrl = null, role = Role.MEMBER))
        items.create(
            id,
            NewItem("Dentist", modules = ItemModules(schedule = Schedule(today), assignment = Assignment.ToMembers(setOf("ana@orbit.app")))),
        )
        spaces.setPermissions(id, Permissions(plan = false))
        auth.signIn("cy@orbit.app", "secret")
        val viewModel = SpaceCalendarViewModel(id, items, spaces, auth)
        watch(viewModel)
        val dentist = viewModel.uiState.first { it.selectedItems.isNotEmpty() }.selectedItems.single()
        assertFalse(dentist.item.canDo)
        assertFalse(dentist.item.canPlan)

        viewModel.complete(dentist.key)
        viewModel.startMove(dentist.item.id)
        assertNull(viewModel.uiState.value.moving)
        viewModel.move(today.plus(1, DateTimeUnit.DAY))

        assertEquals(today, scheduleOf(id)?.date)
        assertTrue(items.observeItems(id).first().single().status is ItemStatus.Open)
    }

    @Test
    fun movingAnItemChangesItsDayAndKeepsItsWindow() = runTest {
        val id = space()
        dated(id, "Trip", today, endDate = today.plus(2, DateTimeUnit.DAY))
        val viewModel = SpaceCalendarViewModel(id, items, spaces, auth)
        watch(viewModel)
        val trip = viewModel.uiState.first { it.selectedItems.isNotEmpty() }.selectedItems.single()

        viewModel.startMove(trip.item.id)
        assertEquals("Trip", viewModel.uiState.value.moving?.title)
        viewModel.move(today.plus(10, DateTimeUnit.DAY))

        val moved = scheduleOf(id)
        assertEquals(today.plus(10, DateTimeUnit.DAY), moved?.date)
        assertEquals(today.plus(12, DateTimeUnit.DAY), moved?.endDate)
        assertNull(viewModel.uiState.value.moving)
        assertFalse(viewModel.uiState.value.failed)
        assertFalse(viewModel.uiState.value.submitting)
    }

    @Test
    fun movingARecurringItemMovesOnlyThisOccurrence() = runTest {
        val id = space()
        items.create(
            id,
            NewItem(
                "Bins",
                modules = ItemModules(schedule = Schedule(today), recurrence = Recurrence.Days(7)),
            ),
        )
        val viewModel = SpaceCalendarViewModel(id, items, spaces, auth)
        watch(viewModel)
        val bins = viewModel.uiState.first { it.selectedItems.isNotEmpty() }.selectedItems.single()

        viewModel.startMove(bins.item.id)
        viewModel.move(today.plus(2, DateTimeUnit.DAY))

        val stored = items.observeItems(id).first().single().modules
        assertEquals(today.plus(2, DateTimeUnit.DAY), stored.schedule?.date)
        assertEquals(Recurrence.Days(7), stored.recurrence)
    }

    @Test
    fun aMoveThatBreaksTheRecurrenceIsFlaggedAndWritesNothing() = runTest {
        val id = space()
        items.create(
            id,
            NewItem(
                "Bins",
                modules = ItemModules(
                    schedule = Schedule(today),
                    recurrence = Recurrence.Days(7, until = today.plus(3, DateTimeUnit.DAY)),
                ),
            ),
        )
        val viewModel = SpaceCalendarViewModel(id, items, spaces, auth)
        watch(viewModel)
        val bins = viewModel.uiState.first { it.selectedItems.isNotEmpty() }.selectedItems.single()

        viewModel.startMove(bins.item.id)
        viewModel.move(today.plus(10, DateTimeUnit.DAY))

        assertTrue(viewModel.uiState.value.failed)
        assertEquals(today, scheduleOf(id)?.date)
    }

    @Test
    fun closingTheMoveSheetWritesNothing() = runTest {
        val id = space()
        dated(id, "Bins", today)
        val viewModel = SpaceCalendarViewModel(id, items, spaces, auth)
        watch(viewModel)
        val bins = viewModel.uiState.first { it.selectedItems.isNotEmpty() }.selectedItems.single()

        viewModel.startMove(bins.item.id)
        viewModel.cancelMove()
        viewModel.move(today.plus(1, DateTimeUnit.DAY))

        assertNull(viewModel.uiState.value.moving)
        assertEquals(today, scheduleOf(id)?.date)
    }

    @Test
    fun aFailedMoveIsFlaggedAndTheNextAttemptClearsIt() = runTest {
        val id = space()
        dated(id, "Bins", today)
        val stored = items.observeItems(id).first()
        val viewModel = SpaceCalendarViewModel(id, FailingItemRepository(items = stored), spaces, auth)
        watch(viewModel)

        viewModel.startMove(stored.single().id)
        viewModel.move(today.plus(1, DateTimeUnit.DAY))

        assertTrue(viewModel.uiState.value.failed)
        assertFalse(viewModel.uiState.value.submitting)
        assertNull(viewModel.uiState.value.moving)
    }

    private fun completion(itemId: String, day: LocalDate, reopened: Boolean = false) = Completion(
        id = "$itemId-$day-$reopened",
        itemId = itemId,
        completedBy = "ana@orbit.app",
        completedAt = day.atTime(12, 0).toInstant(TimeZone.currentSystemDefault()),
        reopened = reopened,
    )

    @Test
    fun aPastDayListsWhatWasCompletedOnItChecked() = runTest {
        val id = space()
        dated(id, "Bins", today)
        val bins = items.observeItems(id).first().single().id
        val yesterday = today.minus(1, DateTimeUnit.DAY)
        val repository = PastCompletionsItemRepository(
            items,
            listOf(completion(bins, yesterday), completion(bins, yesterday.minus(1, DateTimeUnit.DAY))),
        )
        val viewModel = SpaceCalendarViewModel(id, repository, spaces, auth)
        watch(viewModel)

        viewModel.selectDay(yesterday)

        val done = viewModel.uiState.value.completed
        // The item is open again on its next date, and shows checked on the day it was completed.
        assertEquals(listOf("Bins"), done.map { it.item.title })
        assertTrue(done.single().item.done)
        assertTrue(viewModel.uiState.value.selectedItems.isEmpty())
    }

    @Test
    fun todayAndTheFutureListNothingCompletedAndReopeningsDoNotCount() = runTest {
        val id = space()
        dated(id, "Bins", today)
        val bins = items.observeItems(id).first().single().id
        val yesterday = today.minus(1, DateTimeUnit.DAY)
        val repository = PastCompletionsItemRepository(
            items,
            listOf(completion(bins, today), completion(bins, yesterday, reopened = true)),
        )
        val viewModel = SpaceCalendarViewModel(id, repository, spaces, auth)
        watch(viewModel)

        viewModel.selectDay(today)
        assertTrue(viewModel.uiState.value.completed.isEmpty())
        viewModel.selectDay(today.plus(1, DateTimeUnit.DAY))
        assertTrue(viewModel.uiState.value.completed.isEmpty())
        viewModel.selectDay(yesterday)
        assertTrue(viewModel.uiState.value.completed.isEmpty())
    }

    @Test
    fun leavesOutWhatWasCompletedWhenItsReadFails() = runTest {
        val id = space()
        dated(id, "Bins", today)
        val controlled = ControlledItemRepository(items)
        val viewModel = SpaceCalendarViewModel(id, controlled, spaces, auth)
        watch(viewModel)
        viewModel.uiState.first { it.selectedItems.isNotEmpty() }
        controlled.beforeRead = { error("Could not reach the server") }

        viewModel.selectDay(today.minus(1, DateTimeUnit.DAY))

        assertTrue(viewModel.uiState.value.completed.isEmpty())
    }
}
