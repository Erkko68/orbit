package com.orbit.app.feature.item

import androidx.lifecycle.ViewModelStore
import com.orbit.app.core.PlanDraft
import com.orbit.app.domain.model.Assignment
import com.orbit.app.domain.model.AssignmentRecord
import com.orbit.app.domain.model.Item
import com.orbit.app.domain.model.ItemModules
import com.orbit.app.domain.model.ItemStatus
import com.orbit.app.domain.model.NewItem
import com.orbit.app.domain.model.Permissions
import com.orbit.app.domain.model.Role
import com.orbit.app.domain.repository.ItemRepository
import com.orbit.app.testing.FailingItemRepository
import com.orbit.app.testing.FakeSpaceRepository
import com.orbit.app.testing.InMemoryAuthRepository
import com.orbit.app.testing.InMemoryItemRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant

private const val ANA = "ana@orbit.app"
private const val MIKA = "mika@orbit.app"

/** Accepting and declining an item someone else gave you (#91, ADR 0025). Ana owns the space; Mika is a plain member. */
@OptIn(ExperimentalCoroutinesApi::class)
class AssignmentReplyViewModelTest {
    private val auth = InMemoryAuthRepository()
    private val spaces = FakeSpaceRepository.withMembers(
        ANA to Role.OWNER, MIKA to Role.MEMBER,
        permissions = Permissions(plan = false, expenses = false),
    )
    private val items = InMemoryItemRepository(auth, spaces = spaces)
    private val viewModels = ViewModelStore()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        viewModels.clear()
        Dispatchers.resetMain()
    }

    /** Ana creates the item, so she is who assigned it, and Mika opens it. */
    private suspend fun TestScope.asMika(
        assignment: Assignment,
        repository: ItemRepository = items,
    ): Pair<String, ItemViewModel> {
        auth.signIn(ANA, "secret")
        val id = items.create("space-1", NewItem("Bins", modules = ItemModules(assignment = assignment)))
        auth.signIn(MIKA, "secret")
        return id to open(id, repository)
    }

    private suspend fun TestScope.open(id: String, repository: ItemRepository = items): ItemViewModel {
        val model = ItemViewModel("space-1", id, "", repository, spaces, auth, PlanDraft())
        viewModels.put("item", model)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        model.uiState.first { !it.loading && it.members.isNotEmpty() }
        return model
    }

    private suspend fun stored(id: String): Item = items.observeItems("space-1").first().single { it.id == id }

    @Test
    fun anAssigneeOfSomeoneElsesItemIsAskedToReply() = runTest {
        val (_, model) = asMika(Assignment.ToMembers(setOf(MIKA)))

        assertTrue(model.uiState.value.mustReply)
        assertTrue(model.uiState.value.canDecline)
        assertEquals(ANA, model.uiState.value.assignmentRecord.assignedBy)
    }

    @Test
    fun whoGaveThemselvesTheItemIsAskedNothing() = runTest {
        auth.signIn(ANA, "secret")
        val id = items.create("space-1", NewItem("Bins", modules = ItemModules(assignment = Assignment.ToMembers(setOf(ANA)))))
        val model = open(id)

        assertFalse(model.uiState.value.mustReply)
        assertFalse(model.uiState.value.canDecline)
        assertFalse(model.uiState.value.canReply)
    }

    @Test
    fun acceptingMarksTheAssigneeAndStopsAskingWithoutChangingWhoHasIt() = runTest {
        val (id, model) = asMika(Assignment.ToMembers(setOf(MIKA)))

        model.acceptAssignment()

        assertEquals(setOf(MIKA), stored(id).assignmentRecord.acceptedBy)
        assertEquals(Assignment.ToMembers(setOf(MIKA)), stored(id).modules.assignment)
        assertFalse(model.uiState.value.mustReply)
        assertTrue(model.uiState.value.canDecline)
        assertFalse(model.uiState.value.failed)
    }

    @Test
    fun decliningTakesTheAssigneeOffRecordsTheRefusalAndTellsWhoAssigned() = runTest {
        val (id, model) = asMika(Assignment.ToMembers(setOf(MIKA)))

        model.declineAssignment()

        assertEquals(Assignment.Anyone, stored(id).modules.assignment)
        assertEquals(setOf(MIKA), stored(id).assignmentRecord.declinedBy)
        assertEquals(listOf(id to ANA), items.declinesTold)
        assertFalse(model.uiState.value.mustReply)
        assertEquals(1, model.uiState.value.declinedNames.size)
    }

    @Test
    fun decliningLeavesTheOtherAssigneesWithTheItem() = runTest {
        val (id, model) = asMika(Assignment.ToMembers(setOf(MIKA, ANA)))

        model.declineAssignment()

        assertEquals(Assignment.ToMembers(setOf(ANA)), stored(id).modules.assignment)
    }

    @Test
    fun aRotationTurnAsksNoReplyButPassesOnWhenDeclined() = runTest {
        val (id, model) = asMika(Assignment.Rotation(listOf(MIKA, ANA), current = MIKA))

        assertFalse(model.uiState.value.mustReply)
        assertTrue(model.uiState.value.canDecline)
        model.declineAssignment()

        assertEquals(Assignment.Rotation(listOf(MIKA, ANA), current = ANA), stored(id).modules.assignment)
        assertTrue(stored(id).assignmentRecord.declinedBy.isEmpty())
        assertEquals(listOf(id to ANA), items.declinesTold)
    }

    @Test
    fun aMemberWhoIsNotAnAssigneeCannotReply() = runTest {
        auth.signIn(ANA, "secret")
        val id = items.create("space-1", NewItem("Bins", modules = ItemModules(assignment = Assignment.ToMembers(setOf(ANA)))))
        auth.signIn(MIKA, "secret")
        val model = open(id)

        model.acceptAssignment()
        model.declineAssignment()

        assertEquals(AssignmentRecord(ANA, acceptedBy = emptySet()), stored(id).assignmentRecord)
        assertEquals(Assignment.ToMembers(setOf(ANA)), stored(id).modules.assignment)
    }

    @Test
    fun aFailedAcceptanceIsFlaggedAndStillAsksForTheReply() = runTest {
        val item = Item(
            "item-1", "Bins", null, ItemStatus.Open, ANA, Instant.fromEpochSeconds(1),
            ItemModules(assignment = Assignment.ToMembers(setOf(MIKA))), assignmentRecord = AssignmentRecord(ANA),
        )
        auth.signIn(MIKA, "secret")
        val model = open("item-1", FailingItemRepository(items = listOf(item)))

        model.acceptAssignment()

        assertTrue(model.uiState.value.failed)
        assertFalse(model.uiState.value.submitting)
        assertTrue(model.uiState.value.mustReply)
    }

    @Test
    fun aFailedDeclineIsFlaggedAndKeepsTheItemAsItWas() = runTest {
        val item = Item(
            "item-1", "Bins", null, ItemStatus.Open, ANA, Instant.fromEpochSeconds(1),
            ItemModules(assignment = Assignment.ToMembers(setOf(MIKA))), assignmentRecord = AssignmentRecord(ANA),
        )
        auth.signIn(MIKA, "secret")
        val model = open("item-1", FailingItemRepository(items = listOf(item)))

        model.declineAssignment()

        assertTrue(model.uiState.value.failed)
        assertFalse(model.uiState.value.submitting)
        assertEquals(Assignment.ToMembers(setOf(MIKA)), model.uiState.value.assignment)
    }
}
