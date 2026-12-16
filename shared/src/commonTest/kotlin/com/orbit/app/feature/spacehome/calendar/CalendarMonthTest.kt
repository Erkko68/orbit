package com.orbit.app.feature.spacehome.calendar

import com.orbit.app.domain.model.Completion
import com.orbit.app.domain.model.ItemModules
import com.orbit.app.domain.model.NewItem
import com.orbit.app.domain.model.Recurrence
import com.orbit.app.domain.model.Schedule
import com.orbit.app.feature.spacehome.items.SpaceItemsViewModel
import com.orbit.app.testing.ControlledItemRepository
import com.orbit.app.testing.InMemoryAuthRepository
import com.orbit.app.testing.InMemoryItemRepository
import com.orbit.app.testing.InMemorySpaceRepository
import com.orbit.app.testing.PastCompletionsItemRepository
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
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

@OptIn(ExperimentalCoroutinesApi::class)
class CalendarMonthTest {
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

    private fun TestScope.watch(viewModel: SpaceItemsViewModel) =
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

    @Test
    fun opensOnTheMonthWithTodayPickedAndItsDaysMarked() = runTest {
        val id = space()
        dated(id, "Bins", today)
        dated(id, "Trip", firstOfMonth, endDate = firstOfMonth.plus(1, DateTimeUnit.DAY))
        items.create(id, NewItem("Undated"))
        val viewModel = SpaceItemsViewModel(id, items, spaces, auth)
        watch(viewModel)

        val state = viewModel.uiState.first { !it.loading }
        assertEquals(firstOfMonth, state.calendar.month)
        assertEquals(today, state.calendar.selected)
        assertEquals(setOf(today, firstOfMonth, firstOfMonth.plus(1, DateTimeUnit.DAY)), state.calendar.days.keys)
        assertTrue("Bins" in state.calendar.items.map { it.item.title })
    }

    @Test
    fun summarizesCompletedAndLateItemsWithoutLoadingMonthlyHistory() = runTest {
        val id = space()
        val yesterday = today.minus(1, DateTimeUnit.DAY)
        dated(id, "Overdue", yesterday)
        val finished = dated(id, "Finished", today)
        items.complete(id, finished, next = null)
        val viewModel = SpaceItemsViewModel(id, items, spaces, auth)
        watch(viewModel)

        val state = viewModel.uiState.first { !it.loading }
        assertEquals(CalendarDaySummary(done = 1), state.calendar.days[today])
        assertTrue(state.calendar.items.single().item.done)

        if (yesterday.month != today.month) viewModel.previousMonth()
        assertEquals(CalendarDaySummary(open = 1, late = 1), viewModel.uiState.value.calendar.days[yesterday])

        viewModel.goToToday()
        dated(id, "Still open", today)
        assertEquals(CalendarDaySummary(open = 1, done = 1), viewModel.uiState.value.calendar.days[today])
    }

    @Test
    fun pickingADayListsWhatFallsOnIt() = runTest {
        val id = space()
        val later = today.plus(40, DateTimeUnit.DAY)
        dated(id, "Dentist", later)
        val viewModel = SpaceItemsViewModel(id, items, spaces, auth)
        watch(viewModel)

        // The month is loaded one at a time: the day is marked once its month shows.
        while (viewModel.uiState.value.calendar.month != LocalDate(later.year, later.month, 1)) viewModel.nextMonth()
        assertTrue(later in viewModel.uiState.value.calendar.days.keys)

        assertNull(viewModel.uiState.value.pickedDay)

        viewModel.selectDay(later)
        viewModel.switchView()
        assertEquals(later, viewModel.uiState.value.pickedDay)
        assertEquals(listOf("Dentist"), viewModel.uiState.value.calendar.items.map { it.item.title })
    }

    @Test
    fun recurringItemsMarkAndAppearOnEveryOccurrenceInTheMonth() = runTest {
        val id = space()
        val first = LocalDate(today.year, today.month, 1)
        recurring(id, "Bins", first, Recurrence.Days(7))
        val viewModel = SpaceItemsViewModel(id, items, spaces, auth)
        watch(viewModel)

        val expected = generateSequence(first) { it.plus(7, DateTimeUnit.DAY) }
            .takeWhile { it.month == first.month }
            .toList()
        val state = viewModel.uiState.first { !it.loading }
        assertEquals(expected.toSet(), state.calendar.days.keys)

        viewModel.selectDay(expected.last())
        assertEquals(listOf("Bins"), viewModel.uiState.value.calendar.items.map { it.item.title })
    }

    @Test
    fun changingTheMonthPicksItsFirstDayOrToday() = runTest {
        val viewModel = SpaceItemsViewModel(space(), items, spaces, auth)
        watch(viewModel)

        viewModel.nextMonth()
        val next = firstOfMonth.plus(1, DateTimeUnit.MONTH)
        assertEquals(next, viewModel.uiState.value.calendar.month)
        assertEquals(next, viewModel.uiState.value.calendar.selected)

        viewModel.previousMonth()
        assertEquals(today, viewModel.uiState.value.calendar.selected)
        viewModel.previousMonth()
        assertEquals(firstOfMonth.minus(1, DateTimeUnit.MONTH), viewModel.uiState.value.calendar.selected)
    }

    @Test
    fun overlappingWindowsHaveDifferentKeys() = runTest {
        val id = space()
        items.create(
            id, NewItem(
                "Trip", modules = ItemModules(
                    schedule = Schedule(today, endDate = today.plus(3, DateTimeUnit.DAY)),
                    recurrence = Recurrence.Days(1)
                )
            )
        )
        val viewModel = SpaceItemsViewModel(id, items, spaces, auth)
        watch(viewModel)
        val tomorrow = today.plus(1, DateTimeUnit.DAY)
        if (tomorrow.month != today.month) viewModel.nextMonth()
        viewModel.selectDay(tomorrow)
        val rows = viewModel.uiState.value.calendar.items
        assertEquals(2, rows.size)
        assertEquals(2, rows.map { it.key }.distinct().size)
    }

    @Test
    fun todayBringsBackTheCurrentMonthAndDay() = runTest {
        val viewModel = SpaceItemsViewModel(space(), items, spaces, auth)
        watch(viewModel)
        assertFalse(viewModel.uiState.value.calendar.isAwayFrom(today))

        viewModel.nextMonth()
        viewModel.nextMonth()
        assertTrue(viewModel.uiState.value.calendar.isAwayFrom(today))

        viewModel.goToToday()

        assertEquals(firstOfMonth, viewModel.uiState.value.calendar.month)
        assertEquals(today, viewModel.uiState.value.calendar.selected)
        assertFalse(viewModel.uiState.value.calendar.isAwayFrom(today))
    }

    @Test
    fun anotherDayOfTheCurrentMonthAlsoOffersToday() = runTest {
        val viewModel = SpaceItemsViewModel(space(), items, spaces, auth)
        watch(viewModel)

        viewModel.selectDay(firstOfMonth.takeIf { it != today } ?: firstOfMonth.plus(1, DateTimeUnit.DAY))

        assertTrue(viewModel.uiState.value.calendar.isAwayFrom(today))
        viewModel.goToToday()
        assertFalse(viewModel.uiState.value.calendar.isAwayFrom(today))
    }

    private suspend fun scheduleOf(spaceId: String) = items.observeItems(spaceId).first().single().modules.schedule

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
        val viewModel = SpaceItemsViewModel(id, repository, spaces, auth)
        watch(viewModel)

        viewModel.selectDay(yesterday)

        val done = viewModel.uiState.value.calendar.items
        // The item is open again on its next date, and shows checked on the day it was completed.
        assertEquals(listOf("Bins"), done.map { it.item.title })
        assertTrue(done.single().item.done)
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
        val viewModel = SpaceItemsViewModel(id, repository, spaces, auth)
        watch(viewModel)

        viewModel.selectDay(today)
        assertTrue(viewModel.uiState.value.calendar.items.none { it.item.done })
        viewModel.selectDay(today.plus(1, DateTimeUnit.DAY))
        assertTrue(viewModel.uiState.value.calendar.items.none { it.item.done })
        viewModel.selectDay(yesterday)
        assertTrue(viewModel.uiState.value.calendar.items.none { it.item.done })
    }

    @Test
    fun leavesOutWhatWasCompletedWhenItsReadFails() = runTest {
        val id = space()
        dated(id, "Bins", today)
        val controlled = ControlledItemRepository(items)
        val viewModel = SpaceItemsViewModel(id, controlled, spaces, auth)
        watch(viewModel)
        viewModel.uiState.first { it.calendar.items.isNotEmpty() }
        controlled.beforeRead = { error("Could not reach the server") }

        viewModel.selectDay(today.minus(1, DateTimeUnit.DAY))

        assertTrue(viewModel.uiState.value.calendar.items.none { it.item.done })
    }
}
