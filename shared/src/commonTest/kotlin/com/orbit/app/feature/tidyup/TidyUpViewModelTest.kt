package com.orbit.app.feature.tidyup

import com.orbit.app.domain.model.NewItem
import com.orbit.app.domain.repository.ActivityRepository
import com.orbit.app.domain.repository.ItemRepository
import com.orbit.app.domain.usecase.RemovalReason
import com.orbit.app.testing.InMemoryActivityRepository
import com.orbit.app.testing.InMemoryAuthRepository
import com.orbit.app.testing.InMemoryItemRepository
import com.orbit.app.testing.InMemorySpaceRepository
import kotlinx.coroutines.CompletableDeferred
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

@OptIn(ExperimentalCoroutinesApi::class)
class TidyUpViewModelTest {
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

    /** A space with Bins and Rent twice each, and Plants once. */
    private suspend fun TestScope.tidyUp(
        repository: ItemRepository = items,
        activity: ActivityRepository = InMemoryActivityRepository(),
    ): TidyUpViewModel {
        auth.signIn("ana@orbit.app", "secret")
        val spaceId = spaces.createSpace("Flat 4B", accent = 1)
        listOf("Bins", "Rent", "Bins", "Rent", "Plants").forEach { items.create(spaceId, NewItem(it)) }
        return TidyUpViewModel(spaceId, repository, activity, spaces, auth).also { viewModel ->
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        }
    }

    private suspend fun titles() = items.observeItems("space-1").first().map { it.title }.sorted()

    @Test
    fun proposesWhatRepeatsAllTicked() = runTest {
        val state = tidyUp().uiState.value

        assertFalse(state.loading)
        assertEquals(listOf("Bins", "Rent"), state.rows.map { it.title })
        assertTrue(state.rows.all { it.reason == RemovalReason.Duplicate && it.ticked })
        assertEquals(2, state.toDelete)
        assertTrue(state.canDelete)
        assertEquals(5, titles().size)
    }

    @Test
    fun confirmingDeletesOnlyTheTickedOnesInOneBatch() = runTest {
        val viewModel = tidyUp()
        val rent = viewModel.uiState.value.rows.last()

        viewModel.toggle(rent.itemId)
        assertEquals(1, viewModel.uiState.value.toDelete)
        viewModel.confirm()

        assertTrue(viewModel.uiState.value.removed)
        assertEquals(listOf("Bins", "Plants", "Rent", "Rent"), titles())
        assertEquals(1, items.proposedDeletions.size)
    }

    @Test
    fun nothingTickedDeletesNothing() = runTest {
        val viewModel = tidyUp()
        viewModel.uiState.value.rows.forEach { viewModel.toggle(it.itemId) }

        assertFalse(viewModel.uiState.value.canDelete)
        viewModel.confirm()

        assertTrue(items.proposedDeletions.isEmpty())
    }

    @Test
    fun aFailedDeleteSaysSoUntilTheNextTick() = runTest {
        val refusing = object : ItemRepository by items {
            override suspend fun deleteProposed(spaceId: String, itemIds: List<String>) = error("Refused")
        }
        val viewModel = tidyUp(refusing)

        viewModel.confirm()

        val state = viewModel.uiState.value
        assertTrue(state.deleteFailed)
        assertFalse(state.removed)
        assertFalse(state.deleting)
        assertEquals(5, titles().size)

        viewModel.toggle(state.rows.first().itemId)
        assertFalse(viewModel.uiState.value.deleteFailed)
    }

    @Test
    fun whileDeletingNothingElseRuns() = runTest {
        val server = CompletableDeferred<Unit>()
        var deletes = 0
        val slow = object : ItemRepository by items {
            override suspend fun deleteProposed(spaceId: String, itemIds: List<String>) {
                deletes++
                server.await()
            }
        }
        val viewModel = tidyUp(slow)

        viewModel.confirm()
        assertTrue(viewModel.uiState.value.deleting)
        assertFalse(viewModel.uiState.value.canDelete)
        viewModel.confirm()
        viewModel.toggle(viewModel.uiState.value.rows.first().itemId)
        viewModel.reset()

        assertEquals(1, deletes)
        assertEquals(2, viewModel.uiState.value.toDelete)
        server.complete(Unit)
        assertTrue(viewModel.uiState.value.removed)
    }

    @Test
    fun aFailedReadOffersARetryInsteadOfSayingAllIsTidy() = runTest {
        val viewModel = tidyUp(activity = InMemoryActivityRepository(failures = 1))

        assertTrue(viewModel.uiState.value.loadFailed)
        assertFalse(viewModel.uiState.value.canDelete)

        viewModel.retry()

        assertFalse(viewModel.uiState.value.loadFailed)
        assertEquals(2, viewModel.uiState.value.rows.size)
    }

    @Test
    fun closingForgetsWhatWasUnticked() = runTest {
        val viewModel = tidyUp()
        viewModel.toggle(viewModel.uiState.value.rows.first().itemId)

        viewModel.reset()

        assertEquals(2, viewModel.uiState.value.toDelete)
    }
}
