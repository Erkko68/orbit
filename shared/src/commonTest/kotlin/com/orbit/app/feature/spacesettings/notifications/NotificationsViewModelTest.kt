package com.orbit.app.feature.spacesettings.notifications

import com.orbit.app.domain.model.NotificationKind
import com.orbit.app.domain.model.Role
import com.orbit.app.domain.repository.SpaceRepository
import com.orbit.app.testing.FakeSpaceRepository
import com.orbit.app.testing.FlakySpaceRepository
import com.orbit.app.testing.InMemoryAuthRepository
import com.orbit.app.testing.RecordingPushTopics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class NotificationsViewModelTest {
    private val auth = InMemoryAuthRepository()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private suspend fun TestScope.notifications(
        spaces: SpaceRepository,
        push: RecordingPushTopics = RecordingPushTopics(),
    ): NotificationsViewModel {
        auth.signIn("ana", "secret")
        return NotificationsViewModel("space-1", spaces, auth, push).also { viewModel ->
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        }
    }

    private fun team(writeFailure: Exception? = null) =
        FakeSpaceRepository.withMembers("ana" to Role.OWNER, "ben" to Role.MEMBER, writeFailure = writeFailure)

    @Test
    fun `both notices are on until the member turns one off`() = runTest {
        val state = notifications(team()).uiState.value
        assertFalse(state.loading)
        assertTrue(state.changes)
        assertTrue(state.assignments)
        assertTrue(state.enabled)
    }

    @Test
    fun `turning a switch off writes it and leaves the other on`() = runTest {
        val viewModel = notifications(team())
        viewModel.toggle(NotificationKind.CHANGES)
        assertFalse(viewModel.uiState.value.changes)
        assertTrue(viewModel.uiState.value.assignments)
        assertFalse(viewModel.uiState.value.failed)
        assertFalse(viewModel.uiState.value.busy)
        viewModel.toggle(NotificationKind.ASSIGNMENTS)
        assertFalse(viewModel.uiState.value.assignments)
    }

    @Test
    fun `a switch turns back on`() = runTest {
        val viewModel = notifications(team())
        viewModel.toggle(NotificationKind.CHANGES)
        viewModel.toggle(NotificationKind.CHANGES)
        assertTrue(viewModel.uiState.value.changes)
    }

    @Test
    fun `a failed write keeps the switch as it was and says so`() = runTest {
        val viewModel = notifications(team(writeFailure = IllegalStateException("denied")))
        viewModel.toggle(NotificationKind.ASSIGNMENTS)
        assertTrue(viewModel.uiState.value.failed)
        assertTrue(viewModel.uiState.value.assignments)
        assertFalse(viewModel.uiState.value.busy)
    }

    @Test
    fun `the next attempt clears the failure`() = runTest {
        val spaces = team(writeFailure = IllegalStateException("denied"))
        val viewModel = notifications(spaces)
        viewModel.toggle(NotificationKind.CHANGES)
        assertTrue(viewModel.uiState.value.failed)
        spaces.writeFailure = null
        viewModel.toggle(NotificationKind.CHANGES)
        assertFalse(viewModel.uiState.value.failed)
        assertFalse(viewModel.uiState.value.changes)
    }

    @Test
    fun `a failed read blocks the switches until a retry loads`() = runTest {
        val viewModel = notifications(FlakySpaceRepository(memberFailures = 1))
        assertTrue(viewModel.uiState.value.loadFailed)
        assertFalse(viewModel.uiState.value.enabled)
        viewModel.toggle(NotificationKind.CHANGES)
        assertFalse(viewModel.uiState.value.failed)

        viewModel.retry()
        assertFalse(viewModel.uiState.value.loadFailed)
        assertTrue(viewModel.uiState.value.enabled)
    }

    @Test
    fun `a phone that cannot receive pushes has no section`() = runTest {
        assertFalse(notifications(team(), RecordingPushTopics(canReceive = false)).uiState.value.available)
        assertTrue(notifications(team(), RecordingPushTopics(canReceive = true)).uiState.value.available)
    }
}
