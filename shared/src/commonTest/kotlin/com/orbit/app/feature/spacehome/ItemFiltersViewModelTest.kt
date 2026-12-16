package com.orbit.app.feature.spacehome

import com.orbit.app.domain.model.Assignment
import com.orbit.app.domain.model.Checklist
import com.orbit.app.domain.model.ChecklistEntry
import com.orbit.app.domain.model.Completion
import com.orbit.app.domain.model.Cost
import com.orbit.app.domain.model.ItemModules
import com.orbit.app.domain.model.Member
import com.orbit.app.domain.model.NewItem
import com.orbit.app.domain.model.Recurrence
import com.orbit.app.domain.model.Role
import com.orbit.app.domain.model.Schedule
import com.orbit.app.domain.usecase.DateRange
import com.orbit.app.domain.usecase.ItemKindFilter
import com.orbit.app.domain.usecase.MemberFilter
import com.orbit.app.feature.spacehome.items.SpaceItemsViewModel
import com.orbit.app.testing.ControlledItemRepository
import com.orbit.app.testing.FailingMembersSpaceRepository
import com.orbit.app.testing.InMemoryAuthRepository
import com.orbit.app.testing.InMemoryExpenseRepository
import com.orbit.app.testing.InMemoryItemRepository
import com.orbit.app.testing.InMemorySpaceRepository
import com.orbit.app.testing.PastCompletionsItemRepository
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.todayIn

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
    fun tasksCombineEveryKindWithPeople() = runTest {
        val id = seed()
        val vm = SpaceItemsViewModel(id, items, spaces, auth)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        fun titles() = vm.uiState.value.items.map { it.title }.toSet()
        assertEquals(setOf("Anyone", "Ana list", "Bea chore", "Ana bill"), titles())
        vm.selectMemberFilter(MemberFilter.Mine)
        assertEquals(setOf("Ana list", "Ana bill"), titles())
        vm.selectKind(ItemKindFilter.LISTS)
        assertEquals(setOf("Ana list"), titles())
        assertEquals(2, vm.uiState.value.filters.activeCount)
        vm.selectKind(ItemKindFilter.CHORES)
        assertTrue(vm.uiState.value.items.isEmpty())
        vm.openFilters()
        vm.selectMemberFilter(MemberFilter.Member("bea"))
        assertTrue(vm.uiState.value.filters.open)
        assertEquals("bea", vm.uiState.value.filters.selectedMemberId)
        assertEquals(setOf("Bea chore"), titles())
        vm.selectMemberFilter(MemberFilter.Mine)
        vm.selectKind(ItemKindFilter.BILLS)
        assertEquals(setOf("Ana bill"), titles())
        vm.selectMemberFilter(MemberFilter.All)
        vm.selectKind(ItemKindFilter.ALL)
        assertEquals(4, titles().size)
    }

    @Test
    fun aTimeRangeKeepsWhatIsDueByItsEndAndCountsAsAFilter() = runTest {
        val id = seed()
        items.create(id, NewItem("Undated"))
        items.create(id, NewItem("Next year", modules = ItemModules(schedule = Schedule(today.plus(1, DateTimeUnit.YEAR)))))
        val vm = SpaceItemsViewModel(id, items, spaces, auth)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        fun titles() = vm.uiState.value.items.map { it.title }.toSet()
        assertEquals(6, titles().size)
        vm.selectRange(DateRange.TODAY)
        assertEquals(setOf("Anyone", "Ana list", "Bea chore", "Ana bill"), titles())
        assertEquals(1, vm.uiState.value.filters.activeCount)
        vm.selectRange(DateRange.ANY)
        assertEquals(6, titles().size)
    }

    @Test
    fun calendarFiltersMarkersAndPickedDayWithoutChangingTheDate() = runTest {
        val id = seed()
        val vm = SpaceItemsViewModel(id, items, spaces, auth)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        fun titles() = vm.uiState.value.calendar.items.map { it.item.title }.toSet()
        val expected = mapOf(
            ItemKindFilter.ALL to setOf("Anyone", "Ana list", "Bea chore", "Ana bill"),
            ItemKindFilter.LISTS to setOf("Ana list"),
            ItemKindFilter.CHORES to setOf("Bea chore"),
            ItemKindFilter.BILLS to setOf("Ana bill")
        )
        for ((kind, names) in expected) {
            vm.selectKind(kind)
            assertEquals(names, titles())
            assertEquals(setOf(today), vm.uiState.value.calendar.days.keys)
        }
        vm.selectMemberFilter(MemberFilter.Member("bea"))
        assertTrue(titles().isEmpty())
        assertTrue(vm.uiState.value.calendar.days.keys.isEmpty())
        assertEquals(today, vm.uiState.value.calendar.selected)
        vm.selectKind(ItemKindFilter.CHORES)
        assertEquals(setOf("Bea chore"), titles())
        vm.selectMemberFilter(MemberFilter.Mine)
        assertTrue(titles().isEmpty())
        vm.selectKind(ItemKindFilter.LISTS)
        assertEquals(setOf("Ana list"), titles())
        vm.switchView()
        assertEquals(ItemKindFilter.LISTS, vm.uiState.value.filters.selection.kind)
        assertEquals(setOf("Ana list"), titles())
        vm.openFilters()
        vm.dismissFilters()
        assertFalse(vm.uiState.value.filters.open)
        assertEquals(listOf("Ana", "Bea"), vm.uiState.value.filters.members.map { it.name })
    }

    @Test
    fun aFailedMemberReadDoesNotHideTheItems() = runTest {
        val id = seed()
        val vm = SpaceItemsViewModel(id, items, FailingMembersSpaceRepository(spaces), auth)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        vm.selectMemberFilter(MemberFilter.Member("bea"))
        assertEquals("bea", vm.uiState.value.filters.selectedMemberId)
        assertEquals(listOf("Bea chore"), vm.uiState.value.items.map { it.title })
        assertTrue(vm.uiState.value.filters.members.isEmpty())
    }

    @Test
    fun calendarFiltersPastCompletionsAndProjectedRotationsByCurrentFields() = runTest {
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
        val vm = SpaceItemsViewModel(id, repository, spaces, auth)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        vm.selectKind(ItemKindFilter.CHORES)
        vm.selectMemberFilter(MemberFilter.Mine)
        assertTrue(vm.uiState.value.calendar.days.keys.isEmpty())
        vm.selectDay(yesterday)
        assertTrue(vm.uiState.value.calendar.items.isEmpty())
        vm.selectMemberFilter(MemberFilter.Member("bea"))
        assertEquals(
            listOf("Recurring chore" to false, "Recurring chore" to true),
            vm.uiState.value.calendar.items.map { it.item.title to it.item.done },
        )
        vm.selectDay(today)
        val projected = vm.uiState.value.calendar.items.first { it.item.id == chore }
        assertEquals(setOf("bea"), projected.item.faces.map { it.id }.toSet())
        vm.selectMemberFilter(MemberFilter.Mine)
        assertTrue(vm.uiState.value.calendar.items.isEmpty())
    }

    @Test
    fun tasksKeepChoicesThroughAReadFailureAndAnEmptyMemberPickerDoesNotResetThem() = runTest {
        val id = seed()
        val controlled = ControlledItemRepository(items).apply { beforeRead = { error("read failed") } }
        val vm = SpaceItemsViewModel(id, controlled, spaces, auth)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        vm.selectMemberFilter(MemberFilter.Mine)
        vm.selectKind(ItemKindFilter.LISTS)
        assertTrue(vm.uiState.value.loadFailed)
        vm.openFilters()
        vm.dismissFilters()
        controlled.beforeRead = {}
        vm.retry()
        assertFalse(vm.uiState.value.loadFailed)
        assertEquals(listOf("Ana list"), vm.uiState.value.items.map { it.title })
        assertEquals(MemberFilter.Mine, vm.uiState.value.filters.selection.member)
    }

}
