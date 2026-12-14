package com.orbit.app.feature.completed

import com.orbit.app.domain.model.Completion
import com.orbit.app.domain.model.ItemModules
import com.orbit.app.domain.model.NewItem
import com.orbit.app.domain.model.Recurrence
import com.orbit.app.domain.model.Schedule
import com.orbit.app.domain.repository.ItemRepository
import com.orbit.app.domain.repository.SpaceRepository
import com.orbit.app.testing.ControlledItemRepository
import com.orbit.app.testing.FlakySpaceRepository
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
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
class CompletedViewModelTest {
    private val auth = InMemoryAuthRepository()
    private val items = InMemoryItemRepository(auth)
    private val spaces = InMemorySpaceRepository(auth)

    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private suspend fun flat(): String {
        auth.register("ana", "secret", "Ana")
        return spaces.createSpace("Flat", 0)
    }

    private fun TestScope.show(id: String, items: ItemRepository = this@CompletedViewModelTest.items, spaces: SpaceRepository = this@CompletedViewModelTest.spaces) =
        CompletedViewModel(id, items, spaces, auth).also { viewModel ->
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        }

    @Test
    fun listsWhatIsDoneByDayWithWhoDidItAndReopensIt() = runTest {
        val id = flat()
        items.create(id, NewItem("Open"))
        val done = items.create(id, NewItem("Bins"))
        items.complete(id, done, null)
        val viewModel = show(id)

        val day = viewModel.uiState.value.days.single()
        assertEquals(listOf("Bins"), day.items.map { it.title })
        assertEquals("Ana", day.items.single().doneBy)

        viewModel.reopen(done)
        assertTrue(viewModel.uiState.value.items.isEmpty())
        assertFalse(viewModel.uiState.value.submitting)
    }

    @Test
    fun theEarlierOccurrencesOfARepeatAreListedAndCannotBeReopened() = runTest {
        val id = flat()
        val first = LocalDate(2030, 1, 7)
        val plants = items.create(id, NewItem("Plants", modules = ItemModules(schedule = Schedule(first), recurrence = Recurrence.Days(1))))
        items.complete(id, plants, Schedule(first))
        val viewModel = show(id)

        assertTrue(viewModel.uiState.value.items.single().completionId != null)
        viewModel.reopen(plants)
        assertEquals(1, viewModel.uiState.value.items.size)
        assertFalse(viewModel.uiState.value.failed)
    }

    @Test
    fun oneRowIsOpenAtATime() = runTest {
        val viewModel = show(flat())

        viewModel.toggleRow("a")
        viewModel.toggleRow("b")
        assertEquals("b", viewModel.uiState.value.openRow)
        viewModel.toggleRow("b")
        assertNull(viewModel.uiState.value.openRow)
    }

    @Test
    fun aFailedReadOffersARetry() = runTest {
        val id = flat()
        val controlled = ControlledItemRepository(items).apply { beforeRead = { if (readAttempts == 1) error("offline") } }
        val viewModel = show(id, controlled)
        assertTrue(viewModel.uiState.value.loadFailed)

        viewModel.retry()
        assertFalse(viewModel.uiState.value.loadFailed)
    }

    @Test
    fun membersAndOccurrencesThatCannotBeReadDoNotHideTheItems() = runTest {
        val id = flat()
        items.complete(id, items.create(id, NewItem("Bins")), null)
        val noCompletions = object : ItemRepository by items {
            override fun observeRecentCompletions(spaceId: String, since: Instant) = flow<List<Completion>> { error("offline") }
        }
        val viewModel = show(id, noCompletions, FlakySpaceRepository(spaceFailures = 1, memberFailures = 1))

        assertEquals(listOf("Bins"), viewModel.uiState.value.items.map { it.title })
        assertNull(viewModel.uiState.value.items.single().doneBy)
    }

    @Test
    fun aFailedReopenSaysSo() = runTest {
        val id = flat()
        val done = items.create(id, NewItem("Bins"))
        items.complete(id, done, null)
        val failing = object : ItemRepository by items {
            override suspend fun reopen(spaceId: String, itemId: String) = error("offline")
        }
        val viewModel = show(id, failing)

        viewModel.reopen(done)

        assertTrue(viewModel.uiState.value.failed)
        assertFalse(viewModel.uiState.value.submitting)
        assertEquals(1, viewModel.uiState.value.items.size)
    }
}
