package com.orbit.app.core.notification

import co.touchlab.kermit.Logger
import com.orbit.app.domain.repository.AuthRepository
import com.orbit.app.domain.repository.ItemRepository
import com.orbit.app.domain.repository.SpaceRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import orbit.shared.generated.resources.Res
import orbit.shared.generated.resources.notification_item_completed
import org.jetbrains.compose.resources.getString
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds

/**
 * What this phone does with an item change another phone pushed (ADR 0019), even with the app closed: a notice when
 * someone else completed an item the user created or has, then the reminders brought in step with the change. The push
 * carries only ids, so the item is read from Firestore, under the rules.
 */
class ReceivedChanges(
    private val auth: AuthRepository,
    private val spaces: SpaceRepository,
    private val items: ItemRepository,
    private val reminders: ReminderSync,
    private val scheduler: NotificationScheduler,
) {
    /** The push's data: `spaceId`, `itemId`, `event` and `actor`. Returns within [SYNC_WINDOW] or so. */
    suspend fun handle(data: Map<String, String>) {
        val spaceId = data["spaceId"] ?: return
        val itemId = data["itemId"] ?: return
        val actor = data["actor"] ?: return
        if (data["event"] == "completed") {
            try {
                notifyCompleted(spaceId, itemId, actor)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.w(e) { "Could not show the completion of item $itemId" }
            }
        }
        // ponytail: listens for a fixed window, as the system lets a push run only seconds. The cache answers first
        // and the server's copy follows; a phone slower than this catches up when the app opens.
        withTimeoutOrNull(SYNC_WINDOW) { reminders.run() }
    }

    private suspend fun notifyCompleted(spaceId: String, itemId: String, actor: String) {
        val me = auth.session.first()?.id ?: return
        if (actor == me) return
        val item = items.observeItems(spaceId).first().find { it.id == itemId } ?: return
        if (item.createdBy != me && me !in item.modules.assignment?.assigneeIds.orEmpty()) return
        val name = spaces.observeMembers(spaceId).first().find { it.userId == actor }?.displayName ?: return
        val space = spaces.observeSpaces().first().find { it.id == spaceId }?.name.orEmpty()
        // Due now, so it shows at once.
        scheduler.schedule(
            "completed-$itemId",
            Clock.System.now(),
            getString(Res.string.notification_item_completed, name, item.title),
            space,
        )
    }

    private companion object {
        val SYNC_WINDOW = 8.seconds
    }
}
