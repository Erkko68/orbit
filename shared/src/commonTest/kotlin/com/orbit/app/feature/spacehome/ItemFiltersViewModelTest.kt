package com.orbit.app.feature.spacehome

import com.orbit.app.domain.model.*
import com.orbit.app.domain.usecase.ItemKindFilter
import com.orbit.app.domain.usecase.ItemMemberFilter
import com.orbit.app.feature.spacehome.calendar.CalendarView
import com.orbit.app.feature.spacehome.calendar.SpaceCalendarViewModel
import com.orbit.app.feature.spacehome.items.SpaceItemsViewModel
import com.orbit.app.testing.*
import kotlin.test.*
import kotlin.time.Clock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.*
import kotlinx.datetime.*

@OptIn(ExperimentalCoroutinesApi::class)
class ItemFiltersViewModelTest {
    private val auth = InMemoryAuthRepository()
    private val spaces = InMemorySpaceRepository(auth)
    private val items = InMemoryItemRepository(auth, InMemoryExpenseRepository(auth), spaces)
    private val today = Clock.System.todayIn(TimeZone.currentSystemDefault())
    private val ana = "ana"

    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private suspend fun seed(): String {
        auth.register(ana, "secret", "Ana")
        val id = spaces.createSpace("Flat", 0)
        spaces.addMember(id, Member("bea", "Bea", null, Role.MEMBER))
        val schedule = Schedule(today)
        items.create(id, NewItem("Anyone", modules = ItemModules(schedule = schedule, assignment = Assignment.Anyone)))
        items.create(
            id,
            NewItem(
                "Ana list",
                modules = ItemModules(
                    schedule = schedule,
                    assignment = Assignment.ToMembers(setOf(ana)),
                    checklist = Checklist(listOf(ChecklistEntry("milk", "Milk")))
                )
            )
        )
        items.create(
            id,
            NewItem(
                "Bea chore",
                modules = ItemModules(schedule = schedule, assignment = Assignment.Rotation(listOf(ana, "bea"), "bea"))
            )
        )
        items.create(
            id,
            NewItem(
                "Ana bill",
                modules = ItemModules(
                    schedule = schedule,
                    assignment = Assignment.ToMembers(setOf(ana)),
                    cost = Cost(ana, mapOf(ana to 100L))
                )
            )
        )
        return id
    }

    @Test
    fun tasksCombineEveryKindWithPeopleAndKeepTheTurnAndDoneConsistent() = runTest {
        val id = seed()
        val vm = SpaceItemsViewModel(id, items, spaces, auth)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        fun titles() = (vm.uiState.value.items + listOfNotNull(vm.uiState.value.turn)).map { it.title }.toSet()
        assertEquals(setOf("Anyone", "Ana list", "Bea chore", "Ana bill"), titles())
        vm.selectMemberFilter(ItemMemberFilter.Mine)
        assertEquals(setOf("Ana list", "Ana bill"), titles())
        assertEquals("Ana bill", vm.uiState.value.turn?.title)
        vm.selectKind(ItemKindFilter.LISTS)
        assertEquals(setOf("Ana list"), titles())
        assertNull(vm.uiState.value.turn)
        vm.selectKind(ItemKindFilter.CHORES)
        assertTrue(vm.uiState.value.isEmpty)
        vm.openMemberPicker()
        vm.selectMemberFilter(ItemMemberFilter.Member("bea"))
        assertNull(vm.uiState.value.filters.picker)
        assertEquals("Bea", vm.uiState.value.filters.selectedMemberName)
        assertEquals(setOf("Bea chore"), titles())
        vm.selectMemberFilter(ItemMemberFilter.Mine)
        vm.selectKind(ItemKindFilter.BILLS)
        val bill = requireNotNull(vm.uiState.value.turn).id
        vm.complete(bill)
        assertNull(vm.uiState.value.turn)
        assertEquals(listOf("Ana bill"), vm.uiState.value.done.map { it.title })
        vm.selectKind(ItemKindFilter.LISTS)
        assertTrue(vm.uiState.value.done.isEmpty())
        vm.selectMemberFilter(ItemMemberFilter.All)
        vm.selectKind(ItemKindFilter.ALL)
        assertEquals(4, titles().size)
    }

    @Test
    fun calendarFiltersMarkersPickedDayAndAgendaWithoutChangingTheDate() = runTest {
        val id = seed()
        val vm = SpaceCalendarViewModel(id, items, spaces, auth)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        fun titles() = vm.uiState.value.selectedItems.map { it.item.title }.toSet()
        val expected = mapOf(
            ItemKindFilter.ALL to setOf("Anyone", "Ana list", "Bea chore", "Ana bill"),
            ItemKindFilter.LISTS to setOf("Ana list"),
            ItemKindFilter.CHORES to setOf("Bea chore"),
            ItemKindFilter.BILLS to setOf("Ana bill")
        )
        for ((kind, names) in expected) {
            vm.selectKind(kind)
            assertEquals(names, titles())
            assertEquals(setOf(today), vm.uiState.value.marked)
            assertEquals(names, vm.uiState.value.days.flatMap { it.items }.map { it.item.title }.toSet())
        }
        vm.selectMemberFilter(ItemMemberFilter.Member("bea"))
        assertTrue(titles().isEmpty())
        assertTrue(vm.uiState.value.marked.isEmpty())
        assertTrue(vm.uiState.value.agendaEmpty)
        assertEquals(today, vm.uiState.value.selected)
        vm.selectKind(ItemKindFilter.CHORES)
        assertEquals(setOf("Bea chore"), titles())
        vm.selectMemberFilter(ItemMemberFilter.Mine)
        assertTrue(titles().isEmpty())
        vm.selectKind(ItemKindFilter.LISTS)
        assertEquals(setOf("Ana list"), titles())
        vm.selectView(CalendarView.LIST)
        assertEquals(ItemKindFilter.LISTS, vm.uiState.value.filters.selection.kind)
        vm.selectView(CalendarView.MONTH)
        assertEquals(setOf("Ana list"), titles())
        vm.openFilters()
        vm.dismissFilters()
        assertNull(vm.uiState.value.filters.picker)
        assertEquals(listOf("Ana", "Bea"), vm.uiState.value.filters.members.map { it.name })
    }

    @Test
    fun tabsKeepIndependentFiltersAcrossReloadsAndItemChanges() = runTest {
        val id = seed()
        val controlled = ControlledItemRepository(items)
        val tasks = SpaceItemsViewModel(id, controlled, spaces, auth)
        val calendar = SpaceCalendarViewModel(id, controlled, spaces, auth)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { tasks.uiState.collect {} }
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { calendar.uiState.collect {} }
        tasks.selectMemberFilter(ItemMemberFilter.Member("bea"))
        tasks.selectKind(ItemKindFilter.CHORES)
        calendar.selectMemberFilter(ItemMemberFilter.Mine)
        calendar.selectKind(ItemKindFilter.LISTS)
        val chore = tasks.uiState.value.items.single().id
        items.setModule(id, chore, Assignment.Rotation(listOf(ana, "bea"), ana))
        assertTrue(tasks.uiState.value.isEmpty)
        assertEquals(listOf("Ana list"), calendar.uiState.value.selectedItems.map { it.item.title })
        controlled.beforeRead = { error("offline read failed") }
        calendar.nextMonth()
        assertTrue(calendar.uiState.value.loadFailed)
        controlled.beforeRead = {}
        calendar.retry()
        assertFalse(calendar.uiState.value.loadFailed)
        assertEquals(ItemMemberFilter.Mine, calendar.uiState.value.filters.selection.member)
        calendar.goToToday()
        assertEquals(listOf("Ana list"), calendar.uiState.value.selectedItems.map { it.item.title })
        assertEquals(ItemMemberFilter.Member("bea"), tasks.uiState.value.filters.selection.member)
    }

    @Test
    fun failedMemberReadDoesNotHideItemsAndPickerCanBeDismissedInBothTabs() = runTest {
        val id = seed()
        val failedMembers = FailingMembersSpaceRepository(spaces)
        val tasks = SpaceItemsViewModel(id, items, failedMembers, auth)
        val calendar = SpaceCalendarViewModel(id, items, failedMembers, auth)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { tasks.uiState.collect {} }
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { calendar.uiState.collect {} }
        tasks.selectMemberFilter(ItemMemberFilter.Member("bea"))
        calendar.selectMemberFilter(ItemMemberFilter.Member("bea"))
        assertEquals("bea", tasks.uiState.value.filters.selectedMemberName)
        assertEquals(listOf("Bea chore"), tasks.uiState.value.items.map { it.title })
        assertEquals(listOf("Bea chore"), calendar.uiState.value.selectedItems.map { it.item.title })
        tasks.openMemberPicker()
        tasks.dismissFilters()
        assertNull(tasks.uiState.value.filters.picker)
        assertTrue(calendar.uiState.value.filters.members.isEmpty())
    }

    @Test
    fun calendarFiltersPastCompletionsOverdueAndProjectedRotationsByCurrentFields() = runTest {
        val id = seed()
        val yesterday = today.minus(1, DateTimeUnit.DAY)
        val chore = items.create(
            id, NewItem(
                "Recurring chore", modules = ItemModules(
                    schedule = Schedule(yesterday),
                    recurrence = Recurrence.Days(1),
                    assignment = Assignment.Rotation(listOf(ana, "bea"), "bea"),
                )
            )
        )
        val repository = PastCompletionsItemRepository(
            items, listOf(
                Completion("completed", chore, ana, yesterday.atTime(12, 0).toInstant(TimeZone.currentSystemDefault())),
            )
        )
        val vm = SpaceCalendarViewModel(id, repository, spaces, auth)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        vm.selectKind(ItemKindFilter.CHORES)
        vm.selectMemberFilter(ItemMemberFilter.Mine)
        assertTrue(vm.uiState.value.overdue.isEmpty())
        assertTrue(vm.uiState.value.marked.isEmpty())
        vm.selectDay(yesterday)
        assertTrue(vm.uiState.value.completed.isEmpty())
        vm.selectMemberFilter(ItemMemberFilter.Member("bea"))
        assertEquals(listOf("Recurring chore"), vm.uiState.value.completed.map { it.item.title })
        assertEquals(listOf("Recurring chore"), vm.uiState.value.overdue.map { it.item.title })
        vm.selectDay(today)
        val projected = vm.uiState.value.selectedItems.first { it.item.id == chore }
        assertFalse(projected.canComplete)
        assertEquals(setOf("bea"), projected.item.faces.map { it.id }.toSet())
        vm.complete(projected.key)
        assertEquals(yesterday, items.observeItems(id).first().first { it.id == chore }.modules.schedule?.date)
        vm.selectMemberFilter(ItemMemberFilter.Mine)
        assertTrue(vm.uiState.value.selectedItems.isEmpty())
    }

    @Test
    fun tasksKeepChoicesThroughAReadFailureAndAnEmptyMemberPickerDoesNotResetThem() = runTest {
        val id = seed()
        val controlled = ControlledItemRepository(items).apply { beforeRead = { error("read failed") } }
        val vm = SpaceItemsViewModel(id, controlled, spaces, auth)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        vm.selectMemberFilter(ItemMemberFilter.Mine)
        vm.selectKind(ItemKindFilter.LISTS)
        assertTrue(vm.uiState.value.loadFailed)
        vm.openMemberPicker()
        vm.dismissFilters()
        controlled.beforeRead = {}
        vm.retry()
        assertFalse(vm.uiState.value.loadFailed)
        assertEquals(listOf("Ana list"), vm.uiState.value.items.map { it.title })
        assertEquals(ItemMemberFilter.Mine, vm.uiState.value.filters.selection.member)
    }

    @Test
    fun calendarSheetStaysOpenWhileChoosingAndTasksPickersCloseOnSelection() = runTest {
        val id = seed()
        val calendar = SpaceCalendarViewModel(id, items, spaces, auth)
        val tasks = SpaceItemsViewModel(id, items, spaces, auth)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { calendar.uiState.collect {} }
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { tasks.uiState.collect {} }
        calendar.openFilters()
        calendar.selectMemberFilter(ItemMemberFilter.Mine)
        calendar.selectKind(ItemKindFilter.LISTS)
        assertEquals(ItemFilterPicker.ALL, calendar.uiState.value.filters.picker)
        assertEquals(2, calendar.uiState.value.filters.activeCount)
        calendar.dismissFilters()
        assertNull(calendar.uiState.value.filters.picker)
        tasks.openKindPicker()
        assertEquals(ItemFilterPicker.KIND, tasks.uiState.value.filters.picker)
        tasks.selectKind(ItemKindFilter.CHORES)
        assertNull(tasks.uiState.value.filters.picker)
        tasks.openMemberPicker()
        tasks.dismissFilters()
        assertEquals(ItemKindFilter.CHORES, tasks.uiState.value.filters.selection.kind)
        assertEquals(1, tasks.uiState.value.filters.activeCount)
        calendar.selectMemberFilter(ItemMemberFilter.All)
        calendar.selectKind(ItemKindFilter.ALL)
        assertEquals(0, calendar.uiState.value.filters.activeCount)
    }
}
