package com.orbit.app.data.repository

import com.orbit.app.data.mapper.actionKey
import com.orbit.app.data.mapper.activityDocument
import com.orbit.app.data.mapper.targetKey
import com.orbit.app.domain.model.ActivityAction
import com.orbit.app.domain.model.ActivityTarget
import com.orbit.app.domain.repository.AuthRepository
import com.orbit.app.domain.repository.ItemRepository
import com.orbit.app.domain.repository.UndoRepository
import dev.gitlive.firebase.firestore.DocumentReference
import dev.gitlive.firebase.firestore.DocumentSnapshot
import dev.gitlive.firebase.firestore.FieldPath
import dev.gitlive.firebase.firestore.FieldValue
import dev.gitlive.firebase.firestore.FirebaseFirestore
import dev.gitlive.firebase.firestore.Source
import dev.gitlive.firebase.firestore.Timestamp
import dev.gitlive.firebase.firestore.WriteBatch
import kotlinx.serialization.builtins.nullable
import kotlin.time.Instant

/**
 * Undo from the history in Firestore (#84). Each entry of the history keeps the values its change replaced
 * (ADR 0018), so undoing is the opposite write: a creation is deleted, a deletion made again (open and by the one
 * undoing, as the rules for a new item require), an edit or a roll-forward put back field by field, and a plain
 * completion reopened. The opposite write and its own entry in the history go in one batch, so an undo can itself be
 * undone while it is recent, and a whole assistant confirmation goes all together or not at all.
 *
 * Everything is read from the cache the history screen's listeners keep, as the writes that made the entries do, so
 * an undo works offline. Only reopening a plain completion is pushed to the other members, because it goes through
 * [ItemRepository.reopen]; the other undos are not, and those phones catch up when they next open the app.
 */
class FirestoreUndoRepository(
    private val auth: AuthRepository,
    private val firestore: FirebaseFirestore,
    private val items: ItemRepository,
) : UndoRepository {
    override suspend fun undo(spaceId: String, activityId: String) {
        val entry = Entry.of(activity(spaceId).document(activityId).get(Source.CACHE))
        ensureCurrent(spaceId, entry)
        if (entry.target == ActivityTarget.ITEM && entry.action == ActivityAction.COMPLETE && entry.changes.isEmpty()) {
            items.reopen(spaceId, entry.targetId)
            return
        }
        val userId = auth.requireUser().id
        val batch = firestore.batch()
        batch.stage(spaceId, userId, entry)
        writeLocally("Undoing ${actionKey(entry.action)} of ${entry.targetId}") { batch.commit() }
    }

    override suspend fun undoPlan(spaceId: String, planId: String) {
        val entries = activity(spaceId).where { "planId" equalTo planId }.get(Source.CACHE).documents.map { Entry.of(it) }
        check(entries.isNotEmpty()) { "No entries of the plan $planId" }
        entries.forEach { ensureCurrent(spaceId, it) }
        val userId = auth.requireUser().id
        val batch = firestore.batch()
        entries.forEach { batch.stage(spaceId, userId, it) }
        writeLocally("Undoing the plan $planId") { batch.commit() }
    }

    /** Refuses an entry when a later one is about the same target: it is no longer as the entry left it. */
    private suspend fun ensureCurrent(spaceId: String, entry: Entry) {
        val after = Timestamp(entry.at.epochSeconds, entry.at.nanosecondsOfSecond)
        val later = activity(spaceId).where { AT greaterThan after }.get(Source.CACHE).documents.filter {
            it.field<String>("target") == targetKey(entry.target) && it.field<String>("targetId") == entry.targetId
        }
        check(later.isEmpty()) { "${entry.targetId} changed after the entry ${entry.id}" }
    }

    private suspend fun WriteBatch.stage(spaceId: String, userId: String, entry: Entry) {
        val document = firestore.collection(SPACES).document(spaceId)
            .collection(if (entry.target == ActivityTarget.ITEM) ITEMS else EXPENSES).document(entry.targetId)
        when (entry.action) {
            ActivityAction.CREATE -> {
                val before = document.get(Source.CACHE)
                check(before.exists) { "${entry.targetId} is gone already" }
                delete(document)
                val removed = if (entry.target == ActivityTarget.ITEM) before.removedItem() else before.removedExpense()
                log(spaceId, userId, ActivityAction.DELETE, entry, before.title(), removed)
            }

            ActivityAction.DELETE -> {
                val removed = entry.changes
                if (entry.target == ActivityTarget.ITEM) {
                    set(document, recreatedItem(spaceId, userId, removed)) { encodeDefaults = false }
                } else {
                    set(document, recreatedExpense(spaceId, userId, removed)) { encodeDefaults = false }
                }
                log(spaceId, userId, ActivityAction.CREATE, entry, entry.title)
            }

            ActivityAction.EDIT, ActivityAction.COMPLETE -> restore(spaceId, userId, document, entry)
            ActivityAction.REOPEN -> error("A reopening has nothing to undo")
        }
    }

    /** Puts back each field the entry kept, and records which values it replaced so this can be undone too. */
    private suspend fun WriteBatch.restore(spaceId: String, userId: String, document: DocumentReference, entry: Entry) {
        check(entry.changes.isNotEmpty()) { "The entry ${entry.id} kept nothing to put back" }
        val fields = restoredFields(entry.changes)
        val before = document.get(Source.CACHE)
        check(before.exists) { "${entry.targetId} is gone" }
        updateFields(document) {
            encodeDefaults = false
            fields.forEach { field ->
                val path = FieldPath(*field.path.split('.').toTypedArray())
                val value = field.value
                if (value == null) path to FieldValue.delete else path.to(field.serializer, value)
            }
        }
        val replaced = fields.associate { field ->
            // A field that is not there was null; one that is there but unreadable fails the undo instead of being
            // recorded as missing, which undoing the undo would then delete.
            val current = if (before.contains(field.path)) before.get(field.path, field.serializer.nullable) else null
            field.path to activityJson.encodeToString(field.serializer.nullable, current)
        }
        val title = fields.firstOrNull { it.path == "title" }?.value as? String ?: before.title()
        log(spaceId, userId, ActivityAction.EDIT, entry, title, replaced)
    }

    private fun WriteBatch.log(
        spaceId: String,
        userId: String,
        action: ActivityAction,
        entry: Entry,
        title: String,
        changes: Map<String, String> = emptyMap(),
    ) = logActivity(
        firestore, spaceId,
        activityDocument(userId, action, entry.target, entry.targetId, title, changes),
    )

    private fun activity(spaceId: String) = firestore.collection(SPACES).document(spaceId).collection(ACTIVITY)

    private fun DocumentSnapshot.title(): String = field<String>("title").orEmpty()

    /** An entry of the history as undo needs it: what it did to which target, and the values it kept. */
    private class Entry(
        val id: String,
        val action: ActivityAction,
        val target: ActivityTarget,
        val targetId: String,
        val title: String,
        val at: Instant,
        val changes: Map<String, String>,
    ) {
        companion object {
            fun of(document: DocumentSnapshot): Entry {
                check(document.exists) { "No entry of the history ${document.id}" }
                return Entry(
                    id = document.id,
                    action = checkNotNull(ActivityAction.entries.firstOrNull { actionKey(it) == document.field<String>("action") }) {
                        "The entry ${document.id} has an action this build does not know"
                    },
                    target = checkNotNull(ActivityTarget.entries.firstOrNull { targetKey(it) == document.field<String>("target") }) {
                        "The entry ${document.id} has a target this build does not know"
                    },
                    targetId = checkNotNull(document.field<String>("targetId")) { "The entry ${document.id} has no target" },
                    title = document.field<String>("title").orEmpty(),
                    at = checkNotNull(document.instant(AT)) { "The entry ${document.id} has no time" },
                    changes = document.field<Map<String, String>>("changes").orEmpty(),
                )
            }
        }
    }

    private companion object {
        const val AT = "at"
    }
}
