package com.orbit.app.feature.auth

import com.orbit.app.core.notification.ReminderSync
import com.orbit.app.core.notification.SpaceTopicSync
import com.orbit.app.domain.model.Member
import com.orbit.app.domain.model.NotificationKind
import com.orbit.app.domain.model.Permissions
import com.orbit.app.domain.model.Role
import com.orbit.app.domain.model.Space
import com.orbit.app.domain.repository.SpaceRepository
import com.orbit.app.testing.FlakySpaceRepository
import com.orbit.app.testing.InMemoryAuthRepository
import com.orbit.app.testing.InMemoryItemRepository
import com.orbit.app.testing.InMemoryLastSpaceRepository
import com.orbit.app.testing.InMemorySpaceRepository
import com.orbit.app.testing.RecordingNotificationScheduler
import com.orbit.app.testing.RecordingPushTopics
import com.russhwolf.settings.MapSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class SessionViewModelTest {
    @Test
    fun resumingTheSessionRenewsRemindersWithoutSigningInAgain() = runTest {
        val scheduler = RecordingNotificationScheduler()
        val model = SessionViewModel(
            auth, spaces, lastSpace,
            ReminderSync(auth, spaces, InMemoryItemRepository(auth), scheduler, MapSettings()),
            SpaceTopicSync(auth, spaces, RecordingPushTopics(), MapSettings())
        )
        runCurrent()
        val first = scheduler.repeatRefreshes
        model.onResume()
        runCurrent()
        assertEquals(first + 1, scheduler.repeatRefreshes)
    }

    private val auth = InMemoryAuthRepository()
    private val spaces = InMemorySpaceRepository(auth)
    private val lastSpace = InMemoryLastSpaceRepository()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun sessionViewModel(spaces: SpaceRepository = this.spaces) = SessionViewModel(
        auth,
        spaces,
        lastSpace,
        ReminderSync(auth, this.spaces, InMemoryItemRepository(auth), RecordingNotificationScheduler(), MapSettings()),
        SpaceTopicSync(auth, this.spaces, RecordingPushTopics(), MapSettings()),
    )

    private suspend fun SessionViewModel.started() = start.first { it != null }

    @Test
    fun followsSignInAndSignOut() = runTest {
        val viewModel = sessionViewModel()
        assertEquals(SessionStart.SignedOut, viewModel.started())

        auth.signIn("ana@orbit.app", "secret")
        assertEquals(SessionStart.Spaces, viewModel.start.first { it == SessionStart.Spaces })

        auth.signOut()
        assertEquals(SessionStart.SignedOut, viewModel.start.first { it == SessionStart.SignedOut })
    }

    @Test
    fun startsInTheListWhenNoSpaceWasOpened() = runTest {
        auth.signIn("ana@orbit.app", "secret")

        assertEquals(SessionStart.Spaces, sessionViewModel().started())
    }

    @Test
    fun startsInTheLastSpaceWhenTheUserStillBelongsToIt() = runTest {
        auth.signIn("ana@orbit.app", "secret")
        val id = spaces.createSpace("Flat 4B", accent = 0)
        lastSpace.remember(id)

        assertEquals(SessionStart.Space(id), sessionViewModel().started())
    }

    @Test
    fun doesNotReopenAnArchivedSpaceEvenIfTheUserStillBelongsToIt() = runTest {
        auth.signIn("ana@orbit.app", "secret")
        val id = spaces.createSpace("Trip", accent = 0)
        lastSpace.remember(id)
        spaces.setArchived(id, true)

        assertEquals(SessionStart.Spaces, sessionViewModel().started())
        assertEquals(null, lastSpace.lastSpaceId())
    }

    @Test
    fun fallsBackToTheListAndForgetsASpaceTheUserNoLongerBelongsTo() = runTest {
        auth.signIn("ana@orbit.app", "secret")
        spaces.createSpace("Flat 4B", accent = 0)
        lastSpace.remember("a-space-ana-left")

        assertEquals(SessionStart.Spaces, sessionViewModel().started())
        assertEquals(null, lastSpace.lastSpaceId())
    }

    @Test
    fun staysSignedOutWhateverWasOpenedLast() = runTest {
        lastSpace.remember("space-1")

        assertEquals(SessionStart.SignedOut, sessionViewModel().started())
    }

    @Test
    fun startsInTheListButKeepsTheMemoryWhenTheSpacesDoNotArrive() = runTest {
        auth.signIn("ana@orbit.app", "secret")
        lastSpace.remember("space-1")

        assertEquals(SessionStart.Spaces, sessionViewModel(NeverLoadedSpaces).started())
        assertEquals("space-1", lastSpace.lastSpaceId())
    }

    @Test
    fun startsInTheListButKeepsTheMemoryWhenTheSpacesFailToLoad() = runTest {
        auth.signIn("ana@orbit.app", "secret")
        lastSpace.remember("space-1")

        assertEquals(SessionStart.Spaces, sessionViewModel(FlakySpaceRepository(spaceFailures = 1)).started())
        assertEquals("space-1", lastSpace.lastSpaceId())
    }

    /** Offline with nothing cached: the spaces never answer. */
    private object NeverLoadedSpaces : SpaceRepository {
        override fun observeSpaces(): Flow<List<Space>> = flow { awaitCancellation() }

        override fun observeMembers(spaceId: String): Flow<List<Member>> = flow { awaitCancellation() }

        override suspend fun createSpace(name: String, accent: Int, currency: String): String = error("Not used by these tests")

        override suspend fun changeRole(spaceId: String, userId: String, role: Role) = error("Not used by these tests")

        override suspend fun setAway(spaceId: String, from: LocalDate, until: LocalDate) =
            error("Not used by these tests")

        override suspend fun clearAway(spaceId: String) = error("Not used by these tests")

        override suspend fun setNotification(spaceId: String, kind: NotificationKind, enabled: Boolean) =
            error("Not used by these tests")

        override suspend fun joinSpace(code: String): String = error("Not used by these tests")

        override suspend fun renameSpace(spaceId: String, name: String) =
            error("Not used by these tests")

        override suspend fun changeCurrency(spaceId: String, currency: String) = error("Not used by these tests")

        override suspend fun setArchived(spaceId: String, archived: Boolean) = error("Not used by these tests")

        override suspend fun setPermissions(spaceId: String, permissions: Permissions) = error("Not used by these tests")

        override suspend fun leaveSpace(spaceId: String) = error("Not used by these tests")

        override suspend fun removeMember(spaceId: String, userId: String, displayName: String) =
            error("Not used by these tests")

        override suspend fun deleteSpace(spaceId: String) = error("Not used by these tests")

        override suspend fun transferOwnership(spaceId: String, userId: String) = error("Not used by these tests")
    }
}
