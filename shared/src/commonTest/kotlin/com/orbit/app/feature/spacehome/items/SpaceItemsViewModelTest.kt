package com.orbit.app.feature.spacehome.items

import com.orbit.app.domain.model.Assignment
import com.orbit.app.domain.model.Checklist
import com.orbit.app.domain.model.ChecklistEntry
import com.orbit.app.domain.model.ItemModules
import com.orbit.app.domain.model.ItemStatus
import com.orbit.app.domain.model.Member
import com.orbit.app.domain.model.NewItem
import com.orbit.app.domain.model.Permissions
import com.orbit.app.domain.model.Recurrence
import com.orbit.app.domain.model.Role
import com.orbit.app.domain.model.Schedule
import com.orbit.app.domain.model.Space
import com.orbit.app.domain.repository.SpaceRepository
import com.orbit.app.domain.usecase.ItemKindFilter
import com.orbit.app.domain.usecase.MemberFilter
import com.orbit.app.testing.ControlledItemRepository
import com.orbit.app.testing.FakeSpaceRepository
import com.orbit.app.testing.InMemoryAuthRepository
import com.orbit.app.testing.InMemoryItemRepository
import com.orbit.app.testing.InMemorySpaceRepository
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

/** The in-memory user's id is their email. */
private const val ANA = "ana@orbit.app"

@OptIn(ExperimentalCoroutinesApi::class)
class SpaceItemsViewModelTest {
    private val auth = InMemoryAuthRepository()
    private val spaces = InMemorySpaceRepository(auth)
    private val items = InMemoryItemRepository(auth)

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun listsWhatIsToDoAndLeavesOutWhatIsDone() = runTest {
        auth.signIn("ana@orbit.app", "secret")
        val id = spaces.createSpace("Flat 4B", accent = 0)
        items.create(id, NewItem("Book plumber"))
        val dinner = items.create(id, NewItem("Dinner at 20:00"))
        items.complete(id, dinner, null)
        val viewModel = SpaceItemsViewModel(id, items, spaces, auth)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

        assertEquals(listOf("Book plumber"), viewModel.uiState.value.items.map { it.title })
        assertTrue(viewModel.uiState.value.hasAny)
    }

    @Test
    fun oneRowIsOpenAtATimeAndSwitchingTheViewClosesIt() = runTest {
        val viewModel = SpaceItemsViewModel("space-1", items, spaces, auth)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

        viewModel.toggleRow("a")
        viewModel.toggleRow("b")
        assertEquals("b", viewModel.uiState.value.openRow)
        viewModel.toggleRow("b")
        assertNull(viewModel.uiState.value.openRow)

        viewModel.toggleRow("a")
        viewModel.switchView()
        assertTrue(viewModel.uiState.value.onCalendar)
        assertNull(viewModel.uiState.value.openRow)
    }

    @Test
    fun filtersItemsWithTheSelectedChip() = runTest {
        auth.signIn("ana@orbit.app", "secret")
        val id = spaces.createSpace("Flat 4B", accent = 0)
        items.create(id, NewItem("Book plumber"))
        items.create(
            id,
            NewItem("Groceries", modules = ItemModules(checklist = Checklist(listOf(ChecklistEntry("m", "Milk")))))
        )
        items.create(id, NewItem("Empty list", modules = ItemModules(checklist = Checklist(emptyList()))))
        val viewModel = SpaceItemsViewModel(id, items, spaces, auth)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

        val titlesByFilter = ItemKindFilter.entries.associateWith { filter ->
            viewModel.selectKind(filter)
            viewModel.uiState.value.also { assertEquals(filter, it.filters.selection.kind) }.items.map { it.title }
        }

        assertEquals(
            mapOf(
                ItemKindFilter.ALL to listOf("Book plumber", "Groceries", "Empty list"),
                ItemKindFilter.CHORES to emptyList(),
                ItemKindFilter.BILLS to emptyList(),
                ItemKindFilter.LISTS to listOf("Groceries"),
            ),
            titlesByFilter,
        )
    }

    @Test
    fun saysWhenTheItemsFailToLoadAndLoadsThemOnRetry() = runTest {
        auth.signIn("ana@orbit.app", "secret")
        val id = spaces.createSpace("Flat 4B", accent = 0)
        items.create(id, NewItem("Book plumber"))
        val controlled = ControlledItemRepository(items).apply { beforeRead = { error("Could not reach the server") } }
        val viewModel = SpaceItemsViewModel(id, controlled, spaces, auth)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        assertTrue(viewModel.uiState.value.loadFailed)

        controlled.beforeRead = {}
        viewModel.retry()

        assertFalse(viewModel.uiState.value.loadFailed)
        assertEquals(listOf("Book plumber"), viewModel.uiState.value.items.map { it.title })
    }

    @Test
    fun completingSaysSoAndUndoOpensItAgain() = runTest {
        auth.signIn("ana@orbit.app", "secret")
        val id = spaces.createSpace("Flat 4B", accent = 0)
        val itemId = items.create(id, NewItem("Book plumber"))
        val viewModel = SpaceItemsViewModel(id, items, spaces, auth)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        viewModel.toggleRow(itemId)

        viewModel.complete(itemId)
        assertTrue(viewModel.uiState.value.items.isEmpty())
        assertEquals(JustDone(itemId, canUndo = true), viewModel.uiState.value.justDone)
        assertNull(viewModel.uiState.value.openRow)

        viewModel.undo()
        assertEquals(listOf("Book plumber"), viewModel.uiState.value.items.map { it.title })
        assertNull(viewModel.uiState.value.justDone)

        viewModel.complete(itemId)
        viewModel.dismissNotice()
        assertNull(viewModel.uiState.value.justDone)
        viewModel.undo()
        assertTrue(viewModel.uiState.value.items.isEmpty())
    }

    @Test
    fun aFailedUndoLeavesItDoneAndSaysSo() = runTest {
        auth.signIn("ana@orbit.app", "secret")
        val id = spaces.createSpace("Flat 4B", accent = 0)
        val itemId = items.create(id, NewItem("Book plumber"))
        val controlled = ControlledItemRepository(items)
        val viewModel = SpaceItemsViewModel(id, controlled, spaces, auth)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        viewModel.complete(itemId)
        controlled.beforeWrite = { error("Write failed") }

        viewModel.undo()

        assertTrue(viewModel.uiState.value.failed)
        assertFalse(viewModel.uiState.value.submitting)
        assertTrue(viewModel.uiState.value.items.isEmpty())
    }

    @Test
    fun aMemberWhoDoesNotPlanCompletesOnlyWhatIsTheirsOrNoOnes() = runTest {
        auth.signIn(ANA, "secret")
        val id = spaces.createSpace("Flat 4B", accent = 0)
        spaces.addMember(id, Member("cy@orbit.app", "Cy", photoUrl = null, role = Role.MEMBER))
        val anas = items.create(
            id,
            NewItem("Book plumber", modules = ItemModules(assignment = Assignment.ToMembers(setOf(ANA))))
        )
        items.create(id, NewItem("Water plants"))
        spaces.setPermissions(id, Permissions(plan = false))
        auth.signIn("cy@orbit.app", "secret")
        val viewModel = SpaceItemsViewModel(id, items, spaces, auth)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

        val rows = viewModel.uiState.first { it.items.size == 2 }.items.associateBy { it.title }
        assertFalse(rows.getValue("Book plumber").canDo)
        assertTrue(rows.getValue("Water plants").canDo)

        viewModel.complete(anas)
        assertTrue(items.observeItems(id).first().none { it.status is ItemStatus.Done })
    }

    @Test
    fun completingARecurringItemMovesItToItsNextDate() = runTest {
        auth.signIn("ana@orbit.app", "secret")
        val id = spaces.createSpace("Flat 4B", accent = 0)
        val modules = ItemModules(schedule = Schedule(LocalDate(2030, 1, 7)), recurrence = Recurrence.Days(3))
        val itemId = items.create(id, NewItem("Water the plants", modules = modules))
        val viewModel = SpaceItemsViewModel(id, items, spaces, auth)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        viewModel.uiState.first { it.items.isNotEmpty() }

        viewModel.complete(itemId)

        val item =
            items.observeItems(id).first { list -> list.single().modules.schedule?.date == LocalDate(2030, 1, 10) }
                .single()
        assertEquals(ItemStatus.Open, item.status)
        // It moved on to its next date, which an undo cannot take back (ADR 0021).
        assertEquals(JustDone(itemId, canUndo = false), viewModel.uiState.value.justDone)
        viewModel.undo()
        assertEquals(LocalDate(2030, 1, 10), items.observeItems(id).first().single().modules.schedule?.date)
    }

    private fun member(id: String, awayFrom: LocalDate? = null, awayUntil: LocalDate? = null) =
        Member(id, id, photoUrl = null, role = Role.MEMBER, awayFrom = awayFrom, awayUntil = awayUntil)

    @Test
    fun aFailedCompletionReadStillShowsTheItems() = runTest {
        auth.signIn(ANA, "secret")
        val spaceId = spaces.createSpace("Flat 4B", accent = 0)
        items.create(spaceId, NewItem("Water the plants"))
        val repository = ControlledItemRepository(items).apply {
            beforeCompletionRead = { error("History read failed") }
        }
        val viewModel = SpaceItemsViewModel(spaceId, repository, spaces, auth)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        assertFalse(viewModel.uiState.value.loadFailed)
        assertEquals(
            listOf("Water the plants"),
            viewModel.uiState.value.items.map { it.title })
    }

    @Test
    fun completingARotatingItemPassesItOnWithTheNextDate() = runTest {
        auth.signIn(ANA, "secret")
        val team = InMemorySpaceRepository(auth)
        val rotating = InMemoryItemRepository(auth, spaces = team)
        val id = team.createSpace("Flat 4B", accent = 0)
        team.addMember(id, member("ben"))
        team.addMember(id, member("cy"))
        val order = listOf(ANA, "ben", "cy")
        val itemId = rotating.create(
            id,
            NewItem(
                "Take the bins out",
                modules = ItemModules(
                    schedule = Schedule(LocalDate(2030, 1, 7)),
                    recurrence = Recurrence.Days(3),
                    assignment = Assignment.Rotation(order, ANA),
                ),
            ),
        )
        val viewModel = SpaceItemsViewModel(id, rotating, team, auth)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

        viewModel.complete(itemId)

        val item = rotating.observeItems(id).first().single()
        assertEquals(LocalDate(2030, 1, 10), item.modules.schedule?.date)
        assertEquals(Assignment.Rotation(order, "ben"), item.modules.assignment)
    }

    @Test
    fun aRotatingItemSkipsTheMemberWhoIsAwayOnTheNextDate() = runTest {
        auth.signIn(ANA, "secret")
        val team = InMemorySpaceRepository(auth)
        val rotating = InMemoryItemRepository(auth, spaces = team)
        val id = team.createSpace("Flat 4B", accent = 0)
        team.addMember(id, member("ben", LocalDate(2030, 1, 9), LocalDate(2030, 1, 12)))
        team.addMember(id, member("cy"))
        val order = listOf(ANA, "ben", "cy")
        val itemId = rotating.create(
            id,
            NewItem(
                "Take the bins out",
                modules = ItemModules(
                    schedule = Schedule(LocalDate(2030, 1, 7)),
                    recurrence = Recurrence.Days(3),
                    assignment = Assignment.Rotation(order, ANA),
                ),
            ),
        )
        val viewModel = SpaceItemsViewModel(id, rotating, team, auth)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        // The row says who has it next before it is done.
        assertEquals("cy", viewModel.uiState.value.items.single().nextUp)

        viewModel.complete(itemId)

        assertEquals(Assignment.Rotation(order, "cy"), rotating.observeItems(id).first().single().modules.assignment)
    }

    @Test
    fun completingARotatingItemThatDoesNotRecurLeavesItWithItsMember() = runTest {
        auth.signIn(ANA, "secret")
        val team = InMemorySpaceRepository(auth)
        val rotating = InMemoryItemRepository(auth, spaces = team)
        val id = team.createSpace("Flat 4B", accent = 0)
        team.addMember(id, member("ben"))
        val order = listOf(ANA, "ben")
        val itemId =
            rotating.create(id, NewItem("Once", modules = ItemModules(assignment = Assignment.Rotation(order, ANA))))
        val viewModel = SpaceItemsViewModel(id, rotating, team, auth)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

        viewModel.complete(itemId)

        val item = rotating.observeItems(id).first().single()
        assertTrue(item.status is ItemStatus.Done)
        assertEquals(Assignment.Rotation(order, ANA), item.modules.assignment)
    }

    @Test
    fun flagsFailureWhenCompleteFails() = runTest {
        auth.signIn("ana@orbit.app", "secret")
        val id = spaces.createSpace("Flat 4B", accent = 0)
        val itemId = items.create(id, NewItem("Book plumber"))
        val controlled = ControlledItemRepository(items).apply { beforeWrite = { error("Write failed") } }
        val viewModel = SpaceItemsViewModel(id, controlled, spaces, auth)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

        viewModel.complete(itemId)
        val state = viewModel.uiState.first { it.failed }
        assertTrue(state.failed)
        assertFalse(state.submitting)
    }

    @Test
    fun cannotSubmitWhileAlreadySubmitting() = runTest {
        auth.signIn("ana@orbit.app", "secret")
        val id = spaces.createSpace("Flat 4B", accent = 0)
        val itemId = items.create(id, NewItem("Book plumber"))
        var writeCalls = 0
        val controlled = ControlledItemRepository(items).apply {
            beforeWrite = { writeCalls++ }
        }
        val viewModel = SpaceItemsViewModel(id, controlled, spaces, auth)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

        viewModel.complete(itemId)
        assertEquals(1, writeCalls)
        assertFalse(viewModel.uiState.value.submitting)
    }

    @Test
    fun mapsModulesAndUpdatesTheChecklistProgress() = runTest {
        auth.signIn("ana@orbit.app", "secret")
        val members = FakeSpaceRepository(
            Space("space-1", "Flat 4B", 0, listOf("ana")),
            listOf(Member("ana", "Ana López", null, Role.OWNER)),
        )
        val deadline = LocalDate(2026, 10, 26)
        val itemId = items.create(
            "space-1",
            NewItem(
                "Groceries",
                modules = ItemModules(
                    assignment = Assignment.ToMembers(setOf("ana")),
                    schedule = Schedule(date = LocalDate(2026, 10, 24), endDate = deadline),
                    checklist = Checklist(
                        listOf(ChecklistEntry("milk", "Milk", checked = true), ChecklistEntry("bread", "Bread")),
                    ),
                ),
            ),
        )
        val viewModel = SpaceItemsViewModel("space-1", items, members, auth)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

        val card = viewModel.uiState.value.items.single()
        assertEquals(listOf("Ana López"), card.faces.map { it.name })
        assertEquals(deadline, card.dueDate)
        assertEquals(SpaceItemChecklist(left = listOf("Bread"), total = 2), card.checklist)

        items.setEntryChecked("space-1", itemId, "bread", checked = true)
        assertEquals(SpaceItemChecklist(left = emptyList(), total = 2), viewModel.uiState.value.items.single().checklist)
    }

    @Test
    fun keepsMissingModulesAbsentAndAnEmptyChecklistIsNoList() = runTest {
        auth.signIn("ana@orbit.app", "secret")
        items.create("space-1", NewItem("Plain item"))
        items.create("space-1", NewItem("Empty list", modules = ItemModules(checklist = Checklist(emptyList()))))
        val state = SpaceItemsViewModel("space-1", items, spaces, auth).uiState.first { it.items.size == 2 }

        val plain = state.items.first()
        assertTrue(plain.faces.isEmpty())
        assertNull(plain.description)
        assertNull(plain.dueDate)
        assertNull(plain.checklist)
        assertNull(state.items.last().checklist)
    }

    @Test
    fun anyonesItemShowsEveryoneAndAnUnknownAssigneeNobody() = runTest {
        auth.signIn("ana@orbit.app", "secret")
        val everyone = object : SpaceRepository by spaces {
            override fun observeMembers(spaceId: String) =
                flowOf(listOf(Member("ana", "Ana", null, Role.OWNER), Member("mika", "Mika", null, Role.MEMBER)))
        }
        for (assignment in listOf(Assignment.Anyone, Assignment.ToMembers(setOf("missing")))) {
            items.create("space-1", NewItem("Assigned item", modules = ItemModules(assignment = assignment)))
        }
        val state = SpaceItemsViewModel(
            "space-1",
            items,
            everyone,
            auth
        ).uiState.first { it.items.size == 2 && it.items.first().faces.isNotEmpty() }

        assertEquals(listOf(listOf("Ana", "Mika"), emptyList()), state.items.map { card -> card.faces.map { it.name } })
    }

    @Test
    fun aRowCarriesTheDescriptionAndTheTime() = runTest {
        auth.signIn("ana@orbit.app", "secret")
        val time = LocalTime(18, 0)
        items.create(
            "space-1",
            NewItem("Task", "\nSink leaking\nCall first", ItemModules(schedule = Schedule(LocalDate(2026, 10, 26), time = time)))
        )

        val card =
            SpaceItemsViewModel("space-1", items, spaces, auth).uiState.first { it.items.isNotEmpty() }.items.single()

        assertEquals("Sink leaking\nCall first", card.description)
        assertEquals(time, card.dueTime)
    }

    @Test
    fun followsTheMembersWhenTheyChangeOrLeave() = runTest {
        auth.signIn("ana@orbit.app", "secret")
        val member = Member("ana", "Ana López", null, Role.OWNER)
        val memberFlow = MutableStateFlow(listOf(member))
        val members = object : SpaceRepository by spaces {
            override fun observeMembers(spaceId: String) = memberFlow
        }
        val dueDate = LocalDate(2026, 10, 26)
        items.create(
            "space-1",
            NewItem(
                "Book plumber",
                modules = ItemModules(assignment = Assignment.ToMembers(setOf("ana")), schedule = Schedule(dueDate)),
            ),
        )
        val viewModel = SpaceItemsViewModel("space-1", items, members, auth)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        assertEquals(listOf("Ana López"), viewModel.uiState.value.items.single().faces.map { it.name })
        assertEquals(dueDate, viewModel.uiState.value.items.single().dueDate)

        memberFlow.value = listOf(member.copy(displayName = "Ana García"))
        assertEquals(listOf("Ana García"), viewModel.uiState.value.items.single().faces.map { it.name })

        memberFlow.value = emptyList()
        assertTrue(viewModel.uiState.value.items.single().faces.isEmpty())
    }

    @Test
    fun stillListsItemsWhenOpeningTheMemberStreamFails() = runTest {
        auth.signIn("ana@orbit.app", "secret")
        items.create(
            "space-1",
            NewItem("Book plumber", modules = ItemModules(assignment = Assignment.ToMembers(setOf("ana"))))
        )
        val failingMembers = object : SpaceRepository by spaces {
            override fun observeMembers(spaceId: String): kotlinx.coroutines.flow.Flow<List<Member>> =
                error("Member read failed")
        }

        val viewModel = SpaceItemsViewModel("space-1", items, failingMembers, auth)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        val state = viewModel.uiState.value

        assertEquals("Book plumber", state.items.single().title)
        assertTrue(state.items.single().faces.isEmpty())
    }

    private suspend fun assignedTask(title: String, userId: String, due: LocalDate? = null) = items.create(
        "space-1",
        NewItem(
            title,
            modules = ItemModules(
                assignment = Assignment.ToMembers(setOf(userId)),
                schedule = due?.let { Schedule(it) }),
        ),
    )

    @Test
    fun theMineFilterKeepsWhatIsAssignedToTheUser() = runTest {
        auth.signIn("ana@orbit.app", "secret")
        assignedTask("Mine", ANA)
        assignedTask("Theirs", "ben")
        val viewModel = SpaceItemsViewModel("space-1", items, spaces, auth)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

        viewModel.selectMemberFilter(MemberFilter.Mine)

        assertEquals(listOf("Mine"), viewModel.uiState.value.items.map { it.title })
    }

    @Test
    fun givesEachAssigneeTheirPlaceAmongTheMembers() = runTest {
        auth.signIn("ana@orbit.app", "secret")
        val id = spaces.createSpace("Flat 4B", accent = 0)
        spaces.addMember(id, Member("ben", "Ben", photoUrl = null, role = Role.MEMBER))
        items.create(id, NewItem("Theirs", modules = ItemModules(assignment = Assignment.ToMembers(setOf("ben")))))
        items.create(id, NewItem("Everyone's", modules = ItemModules(assignment = Assignment.Anyone)))
        items.create(id, NewItem("Nobody's"))
        val viewModel = SpaceItemsViewModel(id, items, spaces, auth)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

        val faces = viewModel.uiState.value.items.associate { it.title to it.faces.map { face -> face.index } }
        assertEquals(mapOf("Theirs" to listOf(1), "Everyone's" to listOf(0, 1), "Nobody's" to emptyList()), faces)
    }

}
