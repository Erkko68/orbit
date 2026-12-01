package com.orbit.app.core.notification

import co.touchlab.kermit.Logger
import com.orbit.app.domain.repository.AuthRepository
import com.orbit.app.domain.repository.SpaceRepository
import com.russhwolf.settings.Settings
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.retryWhen
import kotlin.time.Duration.Companion.seconds

/**
 * Keeps this phone on the push topic of each space the signed-in user belongs to (ADR 0019), and off the ones they
 * left. Signing out drops the push token, and every topic with it. What it follows is kept in [settings], so a space
 * left while the app was closed is dropped on the next launch.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SpaceTopicSync(
    private val auth: AuthRepository,
    private val spaces: SpaceRepository,
    private val topics: PushTopics,
    private val settings: Settings,
) {
    /** Syncs until cancelled. A failed read leaves the topics as they are and tries again later. */
    suspend fun run() {
        auth.session.map { it?.id }.distinctUntilChanged()
            .flatMapLatest { userId ->
                if (userId == null) flowOf(null) else spaces.observeSpaces().map { all -> all.map { it.id }.toSet() }
            }
            .distinctUntilChanged()
            .retryWhen { cause, _ ->
                Logger.e(cause) { "Syncing push topics failed" }
                delay(RETRY_DELAY)
                true
            }
            .collect(::follow)
    }

    /** Null when signed out. */
    private fun follow(spaceIds: Set<String>?) {
        val followed = settings.getStringOrNull(KEY)?.split(',')?.filter { it.isNotEmpty() }?.toSet().orEmpty()
        if (spaceIds == null) {
            if (followed.isNotEmpty()) topics.forget()
            settings.remove(KEY)
            return
        }
        (followed - spaceIds).forEach { topics.unsubscribe(topicOf(it)) }
        // Every one again, not only the new ones: a new push token starts with no topics.
        spaceIds.forEach { topics.subscribe(topicOf(it)) }
        settings.putString(KEY, spaceIds.joinToString(","))
    }

    private companion object {
        const val KEY = "push_topics"
        val RETRY_DELAY = 30.seconds

        fun topicOf(spaceId: String) = "space-$spaceId"
    }
}
