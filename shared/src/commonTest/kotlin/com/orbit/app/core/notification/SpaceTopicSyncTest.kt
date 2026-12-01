package com.orbit.app.core.notification

import com.orbit.app.domain.repository.SpaceRepository
import com.orbit.app.testing.FlakySpaceRepository
import com.orbit.app.testing.InMemoryAuthRepository
import com.orbit.app.testing.InMemorySpaceRepository
import com.orbit.app.testing.RecordingPushTopics
import com.russhwolf.settings.MapSettings
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class SpaceTopicSyncTest {
    private val auth = InMemoryAuthRepository()
    private val spaces = InMemorySpaceRepository(auth)
    private val topics = RecordingPushTopics()
    private val settings = MapSettings()

    private fun TestScope.startSync(spaces: SpaceRepository = this@SpaceTopicSyncTest.spaces) {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            SpaceTopicSync(auth, spaces, topics, settings).run()
        }
    }

    @Test
    fun followsEverySpaceOfTheSignedInUser() = runTest {
        auth.signIn("ana@orbit.app", "secret")
        val flat = spaces.createSpace("Flat 4B", accent = 0)
        startSync()

        val trip = spaces.createSpace("Trip", accent = 1)

        assertEquals(setOf("space-$flat", "space-$trip"), topics.subscribed)
    }

    @Test
    fun leavingASpaceDropsItsTopic() = runTest {
        auth.signIn("ana@orbit.app", "secret")
        val flat = spaces.createSpace("Flat 4B", accent = 0)
        val trip = spaces.createSpace("Trip", accent = 1)
        startSync()

        spaces.deleteSpace(trip)

        assertEquals(setOf("space-$flat"), topics.subscribed)
    }

    @Test
    fun aSpaceLeftWhileTheAppWasClosedIsDroppedOnLaunch() = runTest {
        settings.putString("push_topics", "gone")
        topics.subscribe("space-gone")
        auth.signIn("ana@orbit.app", "secret")
        startSync()

        assertTrue("space-gone" !in topics.subscribed)
    }

    @Test
    fun signingOutDropsThePushToken() = runTest {
        auth.signIn("ana@orbit.app", "secret")
        spaces.createSpace("Flat 4B", accent = 0)
        startSync()

        auth.signOut()

        assertEquals(1, topics.forgotten)
        assertTrue(topics.subscribed.isEmpty())
    }

    @Test
    fun aSignedOutLaunchWithNothingFollowedKeepsTheToken() = runTest {
        startSync()

        assertEquals(0, topics.forgotten)
    }

    @Test
    fun aFailedReadTriesAgainLater() = runTest {
        auth.signIn("ana@orbit.app", "secret")
        startSync(FlakySpaceRepository(spaceFailures = 1))
        assertTrue(topics.subscribed.isEmpty())

        advanceTimeBy(31.seconds)
        runCurrent()

        assertEquals(setOf("space-space-1"), topics.subscribed)
    }
}
