package com.orbit.app.core.notification

import co.touchlab.kermit.Logger
import com.orbit.app.domain.model.Assignment
import com.orbit.app.domain.model.Item
import com.orbit.app.domain.model.NotificationKind
import com.orbit.app.domain.repository.AuthRepository
import com.orbit.app.domain.repository.ItemRepository
import com.orbit.app.domain.repository.SpaceRepository
import com.russhwolf.settings.Settings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import orbit.shared.generated.resources.Res
import orbit.shared.generated.resources.notification_item_assigned
import orbit.shared.generated.resources.notification_item_completed
import orbit.shared.generated.resources.notification_item_declined
import orbit.shared.generated.resources.notification_item_turn
import org.jetbrains.compose.resources.getString
import kotlin.time.Duration.Companion.seconds

/**
 * Handles a pushed item change (ADR 0019), even with the app closed: a new assignment or a relevant completion
 * shows one notice, then reminders follow the change. The push carries only ids; the item is read under the rules.
 */
class ReceivedChanges(
    private val auth: AuthRepository,
    private val spaces: SpaceRepository,
    private val items: ItemRepository,
    private val reminders: ReminderSync,
    private val scheduler: NotificationScheduler,
    private val settings: Settings,
) {
    private val noticeMutex = Mutex()

    /** The push's data: `spaceId`, `itemId`, `event` and `actor`. Returns within [SYNC_WINDOW] or so. */
    suspend fun handle(data: Map<String, String>) {
        val spaceId = data["spaceId"] ?: return
        val itemId = data["itemId"] ?: return
        val actor = data["actor"] ?: return
        if (data["event"] !in EVENTS) return
        try {
            withTimeoutOrNull(NOTICE_BUDGET) {
                noticeMutex.withLock { notifyChange(spaceId, itemId, actor, data) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logger.w(e) { "Could not show the change of item $itemId" }
        }
        // ponytail: listens for a fixed window, as the system lets a push run only seconds. The cache answers first
        // and the server's copy follows; a phone slower than this catches up when the app opens.
        withTimeoutOrNull(SYNC_WINDOW) { reminders.run() }
    }

    private suspend fun notifyChange(spaceId: String, itemId: String, actor: String, data: Map<String, String>) {
        val me = auth.session.first()?.id ?: return
        if (actor == me) return
        val assigned = data["assignedIds"]?.let { Json.decodeFromString<List<String>>(it) }.orEmpty()
        val assignment = me in assigned
        // Whoever assigned an item is told when its assignee declines it (ADR 0026).
        val declined = data["declinedTo"] == me
        if (!assignment && !declined && data["event"] != "completed") return
        val changeId = data["changeId"]
        if ((assignment || declined) && changeId.isNullOrBlank()) return
        val key = Json.encodeToString(listOf(me, spaceId, itemId, actor, changeId.orEmpty()))
        val shown = settings.getStringOrNull(SHOWN)?.let { Json.decodeFromString<List<String>>(it) }.orEmpty()
        if (changeId != null && key in shown) return
        // Check membership and current responsibility under Firestore's rules, even for an old topic subscription.
        val space = spaces.observeSpaces().first().find { it.id == spaceId } ?: return
        val members = spaces.observeMembers(spaceId).first()
        // The user's own choice for this space (#103): a notice they turned off is never shown, and not remembered as
        // shown either. Only this notice goes: the reminder sync that follows [handle] runs all the same.
        val kind = if (assignment || declined) NotificationKind.ASSIGNMENTS else NotificationKind.CHANGES
        if (members.find { it.userId == me }?.wants(kind) == false) return
        val item = noticeItem(spaceId, itemId, me, actor, assignment, declined) ?: return
        val name = members.find { it.userId == actor }?.displayName ?: return
        val title = when {
            assignment && data["turn"] == "true" -> getString(Res.string.notification_item_turn, item.title)
            assignment -> getString(Res.string.notification_item_assigned, name, item.title)
            declined -> getString(Res.string.notification_item_declined, name, item.title)
            else -> getString(Res.string.notification_item_completed, name, item.title)
        }
        // Due now, so it shows at once.
        scheduler.showNow(
            when {
                assignment -> "assigned-$itemId"
                declined -> "declined-$itemId"
                else -> "completed-$itemId"
            },
            title,
            space.name,
        )
        if (changeId != null) settings.putString(SHOWN, Json.encodeToString((shown + key).takeLast(REMEMBERED_CHANGES)))
    }

    private suspend fun noticeItem(
        spaceId: String,
        itemId: String,
        me: String,
        actor: String,
        assignment: Boolean,
        declined: Boolean,
    ): Item? {
        // A decline is for whoever assigned the item, and the actor must have declined it: a `member` assignment records
        // who did, and a rotation's turn only moves on.
        val declineOf = { item: Item ->
            item.id == itemId && item.assignmentRecord.assignedBy == me &&
                (actor in item.assignmentRecord.declinedBy || item.modules.assignment is Assignment.Rotation)
        }
        // A listener may answer from an older cache first. Let the server's assignment or decline follow within the
        // notice budget.
        val item = items.observeItems(spaceId).first { list ->
            when {
                assignment -> list.any { it.id == itemId && me in it.modules.assignment?.assigneeIds.orEmpty() }
                declined -> list.any(declineOf)
                else -> true
            }
        }.find { it.id == itemId } ?: return null
        if (declined && !assignment) return item.takeIf(declineOf)
        return item.takeIf { me in it.modules.assignment?.assigneeIds.orEmpty() || (!assignment && it.createdBy == me) }
    }

    private companion object {
        /** The events the server sends for an item. */
        val EVENTS = setOf("changed", "completed")

        /** How long a notice may take to read the item, so a slow phone never holds the push past the system's limit. */
        val NOTICE_BUDGET = 4.seconds

        val SYNC_WINDOW = 8.seconds

        /** How many shown changes are kept to skip a push delivered twice: a few days of activity, not a growing list. */
        const val REMEMBERED_CHANGES = 128
        const val SHOWN = "shown_item_changes"
    }
}
