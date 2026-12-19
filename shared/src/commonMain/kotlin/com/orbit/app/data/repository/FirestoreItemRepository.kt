package com.orbit.app.data.repository

import co.touchlab.kermit.Logger
import com.orbit.app.core.today
import com.orbit.app.data.mapper.ACTION_REOPEN
import com.orbit.app.data.mapper.AssignmentDocument
import com.orbit.app.data.mapper.ChecklistDocument
import com.orbit.app.data.mapper.CompletionDocument
import com.orbit.app.data.mapper.CostDocument
import com.orbit.app.data.mapper.EffortDocument
import com.orbit.app.data.mapper.EntryDocument
import com.orbit.app.data.mapper.RecurrenceDocument
import com.orbit.app.data.mapper.ReminderDocument
import com.orbit.app.data.mapper.STATUS_DONE
import com.orbit.app.data.mapper.STATUS_OPEN
import com.orbit.app.data.mapper.ScheduleDocument
import com.orbit.app.data.mapper.StoredItem
import com.orbit.app.data.mapper.activityDocument
import com.orbit.app.data.mapper.assignmentDocument
import com.orbit.app.data.mapper.checklistDocument
import com.orbit.app.data.mapper.costDocument
import com.orbit.app.data.mapper.expenseDocument
import com.orbit.app.data.mapper.itemDocument
import com.orbit.app.data.mapper.mapItem
import com.orbit.app.data.mapper.moduleKey
import com.orbit.app.data.mapper.recurrenceDocument
import com.orbit.app.data.mapper.reminderDocument
import com.orbit.app.data.mapper.scheduleDocument
import com.orbit.app.domain.model.ActivityAction
import com.orbit.app.domain.model.ActivityTarget
import com.orbit.app.domain.model.Assignment
import com.orbit.app.domain.model.AssignmentRecord
import com.orbit.app.domain.model.Checklist
import com.orbit.app.domain.model.Completion
import com.orbit.app.domain.model.Cost
import com.orbit.app.domain.model.Effort
import com.orbit.app.domain.model.Item
import com.orbit.app.domain.model.Member
import com.orbit.app.domain.model.Module
import com.orbit.app.domain.model.ModuleType
import com.orbit.app.domain.model.NewItem
import com.orbit.app.domain.model.Recurrence
import com.orbit.app.domain.model.Reminder
import com.orbit.app.domain.model.Schedule
import com.orbit.app.domain.repository.AuthRepository
import com.orbit.app.domain.repository.ItemRepository
import com.orbit.app.domain.usecase.calculateFairness
import com.orbit.app.domain.usecase.canDecline
import com.orbit.app.domain.usecase.declined
import com.orbit.app.domain.usecase.effortWindow
import com.orbit.app.domain.usecase.itemCostExpense
import com.orbit.app.domain.usecase.mustReply
import com.orbit.app.domain.usecase.nextTurn
import com.orbit.app.domain.usecase.recordAfterWrite
import com.orbit.app.domain.usecase.turnLoad
import dev.gitlive.firebase.firestore.Direction
import dev.gitlive.firebase.firestore.DocumentSnapshot
import dev.gitlive.firebase.firestore.FieldPath
import dev.gitlive.firebase.firestore.FieldValue
import dev.gitlive.firebase.firestore.FieldsAndValuesUpdateDSL
import dev.gitlive.firebase.firestore.FirebaseFirestore
import dev.gitlive.firebase.firestore.Source
import dev.gitlive.firebase.firestore.Timestamp
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

/**
 * Items in Firestore (ADR 0002), read through a live listener that Firestore's offline cache answers
 * first. Every write is narrow: one core field, one module or one checklist entry, by field path, so
 * concurrent edits merge and keys written by a newer build survive. A write that can move a reminder or
 * show a notice is pushed to the other members once Firestore has it (ADR 0019).
 */
class FirestoreItemRepository(
    private val auth: AuthRepository,
    private val firestore: FirebaseFirestore,
    private val push: ItemChangePush,
) : ItemRepository {
    /** Refused while a space made a moment ago is not on the server yet, so asked again for a few seconds. */
    override fun observeItems(spaceId: String): Flow<List<Item>> =
        items(spaceId).orderBy(CREATED_AT).snapshots.map { snapshot ->
            snapshot.documents.mapNotNull(::toItem)
        }.flowOn(Dispatchers.Default).retryWhileRefused()

    /** The item and its entry in the history go in one batch (#83). */
    override suspend fun create(spaceId: String, item: NewItem): String {
        val userId = auth.requireUser().id
        val document = items(spaceId).document
        val batch = firestore.batch()
        batch.set(document, itemDocument(spaceId, item, userId)) { encodeDefaults = false }
        batch.logActivity(
            firestore, spaceId,
            activityDocument(userId, ActivityAction.CREATE, ActivityTarget.ITEM, document.id, item.title),
        )
        val change = assignmentPushChange(document.id, null, item.modules.assignment)
        push.writePushed("Item ${document.id}", spaceId, listOf(change)) { batch.commit() }
        return document.id
    }

    /** Its entry in the history keeps every field the delete takes away, read from the cache the screen keeps. */
    override suspend fun delete(spaceId: String, itemId: String) {
        val userId = auth.requireUser().id
        val document = items(spaceId).document(itemId)
        val before = document.get(Source.CACHE)
        val batch = firestore.batch()
        batch.delete(document)
        batch.logActivity(
            firestore, spaceId,
            activityDocument(userId, ActivityAction.DELETE, ActivityTarget.ITEM, itemId, titleOf(before), before.removedItem()),
        )
        push.writePushed("Deleting item $itemId", spaceId, listOf(ItemPushChange(itemId))) { batch.commit() }
    }

    override suspend fun deleteProposed(spaceId: String, itemIds: List<String>) {
        val userId = auth.requireUser().id
        val batch = firestore.batch()
        val planId = firestore.collection(SPACES).document(spaceId).collection(ACTIVITY).document.id
        itemIds.distinct().forEach { itemId ->
            val document = items(spaceId).document(itemId)
            val before = document.get(Source.CACHE)
            batch.delete(document)
            batch.logActivity(
                firestore, spaceId,
                activityDocument(
                    userId, ActivityAction.DELETE, ActivityTarget.ITEM, itemId, titleOf(before), before.removedItem(), planId,
                ),
            )
        }
        val changes = itemIds.distinct().map { ItemPushChange(it) }
        push.writePushed("Deleting ${itemIds.size} items the assistant proposed", spaceId, changes) { batch.commit() }
    }

    override suspend fun rename(spaceId: String, itemId: String, title: String) =
        update(spaceId, itemId, { mapOf(it.previous<String>("title")) }, change = { ItemPushChange(itemId) }, title) {
            FieldPath("title") to title
        }

    override suspend fun setDescription(spaceId: String, itemId: String, description: String?) =
        update(spaceId, itemId, { before ->
            listOfNotNull(
                before.previous<String>("description"),
                before.previous<String>("details").takeIf { before.field<String>("details") != null },
            ).toMap()
        }) {
            FieldPath("description") to (description ?: FieldValue.delete)
            FieldPath("details") to FieldValue.delete
        }

    override suspend fun setModule(spaceId: String, itemId: String, module: Module) {
        // Who wrote an assignment, and who has answered it, go with it (ADR 0026).
        val record = if (module is Assignment) recordFor(spaceId, itemId, module) else AssignmentRecord()
        update(
            spaceId,
            itemId,
            { mapOf(it.previousModule(module.type)) },
            change = { before -> assignmentPushChange(itemId, before, module as? Assignment) },
        ) {
            val path = FieldPath(MODULES, moduleKey(module.type))
            when (module) {
                is Schedule -> path.to(ScheduleDocument.serializer(), scheduleDocument(module))
                is Recurrence -> path.to(RecurrenceDocument.serializer(), recurrenceDocument(module))
                is Assignment -> path.to(AssignmentDocument.serializer(), assignmentDocument(module, record))
                is Checklist -> path.to(ChecklistDocument.serializer(), checklistDocument(module))
                is Reminder -> path.to(ReminderDocument.serializer(), reminderDocument(module))
                is Cost -> path.to(CostDocument.serializer(), costDocument(module))
                is Effort -> path.to(EffortDocument.serializer(), EffortDocument(module.minutes))
            }
        }
    }

    /** The record [assignment] gets when the signed-in user writes it over the one the cache holds. */
    private suspend fun recordFor(spaceId: String, itemId: String, assignment: Assignment): AssignmentRecord {
        val userId = auth.requireUser().id
        val item = toItem(items(spaceId).document(itemId).get(Source.CACHE))
        return recordAfterWrite(
            item?.modules?.assignment,
            item?.assignmentRecord ?: AssignmentRecord(),
            assignment,
            userId,
        )
    }

    override suspend fun removeModule(spaceId: String, itemId: String, type: ModuleType) =
        update(spaceId, itemId, { mapOf(it.previousModule(type)) }, change = { ItemPushChange(itemId) }) {
            FieldPath(MODULES, moduleKey(type)) to FieldValue.delete
        }

    override suspend fun acceptAssignment(spaceId: String, itemId: String) {
        val userId = auth.requireUser().id
        val item = checkNotNull(toItem(items(spaceId).document(itemId).get(Source.CACHE))) { "No item $itemId" }
        check(item.mustReply(userId)) { "Item $itemId asks nothing of the signed-in user" }
        update(spaceId, itemId, { mapOf(it.previousModule(ModuleType.ASSIGNMENT)) }) {
            FieldPath(MODULES, moduleKey(ModuleType.ASSIGNMENT), "acceptedBy") to FieldValue.arrayUnion(userId)
        }
    }

    /**
     * A rotation's turn passes with the same narrow write as a completion's, to whoever is not away today. A `member`
     * assignment is rewritten without the user, keeping who refused it. Either way whoever assigned it is told.
     */
    override suspend fun declineAssignment(spaceId: String, itemId: String) {
        val userId = auth.requireUser().id
        val item = checkNotNull(toItem(items(spaceId).document(itemId).get(Source.CACHE))) { "No item $itemId" }
        check(item.canDecline(userId)) { "Item $itemId cannot be declined by the signed-in user" }
        val assignment = checkNotNull(item.modules.assignment) { "Item $itemId has no assignment" }
        val turn = (assignment as? Assignment.Rotation)?.let { rotation ->
            val members = rotationMembers(spaceId)
            val load = if (item.modules.fairTurns) fairLoad(spaceId, members, itemId, Clock.System.now()) else emptyMap()
            nextTurn(rotation, members, today(), load, declining = true)
                .also { check(it != rotation.current) { "Nobody else can take item $itemId" } }
        }
        val (after, _) = declined(assignment, item.assignmentRecord, userId, turn)
        val toldAssigner = item.assignmentRecord.assignedBy?.takeIf { it != userId }
        update(
            spaceId,
            itemId,
            { mapOf(it.previousModule(ModuleType.ASSIGNMENT)) },
            change = { before -> assignmentPushChange(itemId, before, after).copy(declinedTo = toldAssigner) },
        ) {
            val module = moduleKey(ModuleType.ASSIGNMENT)
            if (turn != null) {
                FieldPath(MODULES, module, "assigneeIds") to listOf(turn)
            } else {
                // Only this member's entries change, so a reply another member just wrote is not erased.
                FieldPath(MODULES, module, "assigneeIds") to FieldValue.arrayRemove(userId)
                FieldPath(MODULES, module, "acceptedBy") to FieldValue.arrayRemove(userId)
                FieldPath(MODULES, module, "declinedBy") to FieldValue.arrayUnion(userId)
                if (after == Assignment.Anyone) FieldPath(MODULES, module, "mode") to "anyone"
            }
        }
    }

    override suspend fun setEntryChecked(spaceId: String, itemId: String, entryId: String, checked: Boolean) =
        update(spaceId, itemId, { mapOf(it.previous<Boolean>("${entryKey(entryId)}.checked")) }) {
            FieldPath(MODULES, moduleKey(ModuleType.CHECKLIST), "entries", entryId, "checked") to checked
        }

    override suspend fun addEntry(spaceId: String, itemId: String, text: String, quantity: Int?, order: Int) {
        val entryId = items(spaceId).document.id
        update(spaceId, itemId, { mapOf(it.previous<EntryDocument>(entryKey(entryId))) }) {
            entryPath(entryId).to(EntryDocument.serializer(), EntryDocument(text, false, quantity, order))
        }
    }

    override suspend fun updateEntry(spaceId: String, itemId: String, entryId: String, text: String, quantity: Int?) =
        update(spaceId, itemId, { before ->
            mapOf(
                before.previous<String>("${entryKey(entryId)}.text"),
                before.previous<Int>("${entryKey(entryId)}.quantity"),
            )
        }) {
            FieldPath(MODULES, moduleKey(ModuleType.CHECKLIST), "entries", entryId, "text") to text
            FieldPath(MODULES, moduleKey(ModuleType.CHECKLIST), "entries", entryId, "quantity") to
                (quantity ?: FieldValue.delete)
        }

    override suspend fun removeEntry(spaceId: String, itemId: String, entryId: String) =
        update(spaceId, itemId, { mapOf(it.previous<EntryDocument>(entryKey(entryId))) }) {
            entryPath(entryId) to FieldValue.delete
        }

    override fun observeCompletions(spaceId: String, itemId: String): Flow<List<Completion>> =
        completions(spaceId)
            .where { "itemId" equalTo itemId }
            .orderBy(COMPLETED_AT, Direction.DESCENDING)
            .limit(LATEST_COMPLETIONS)
            .snapshots.map { snapshot -> snapshot.documents.mapNotNull(::toCompletion) }
            .flowOn(Dispatchers.Default)
            .retryWhileRefused()

    override fun observeMemberCompletions(spaceId: String, userId: String): Flow<List<Completion>> =
        completions(spaceId)
            .where { COMPLETED_BY equalTo userId }
            .orderBy(COMPLETED_AT, Direction.DESCENDING)
            .limit(LATEST_COMPLETIONS)
            .snapshots.map { snapshot -> snapshot.documents.mapNotNull(::toCompletion) }
            .flowOn(Dispatchers.Default)
            .retryWhileRefused()

    override fun observeRecentCompletions(spaceId: String, since: Instant): Flow<List<Completion>> =
        recentCompletions(spaceId, since).snapshots.map { snapshot -> snapshot.documents.mapNotNull(::toCompletion) }
            .flowOn(Dispatchers.Default)
            .retryWhileRefused()

    private fun recentCompletions(spaceId: String, since: Instant) = completions(spaceId)
        .where { COMPLETED_AT greaterThanOrEqualTo Timestamp(since.epochSeconds, since.nanosecondsOfSecond) }

    private suspend fun rotationMembers(spaceId: String) =
        firestore.collection(SPACES).document(spaceId).collection(MEMBERS).get(Source.CACHE).documents.map { it.toMember() }

    /**
     * What a fair turn of [itemId] weighs (ADR 0015). Uses current history when online and Firestore's cached history
     * when offline; the items held come from the cache the screen's listeners keep.
     */
    private suspend fun fairLoad(
        spaceId: String,
        members: List<Member>,
        itemId: String,
        now: Instant,
        pending: Completion? = null,
    ): Map<String, Long> {
        val history = recentCompletions(spaceId, now - effortWindow).get().documents.mapNotNull(::toCompletion)
        val shares = calculateFairness(history + listOfNotNull(pending), members.map { it.userId }, now)
        return turnLoad(shares, items(spaceId).get(Source.CACHE).documents.mapNotNull(::toItem), itemId)
    }

    /**
     * Who has a rotating [item] after this completion: it passes on with the roll-forward, to whoever is not away on
     * the [next] occurrence, or null when the item does not rotate. With fair turns, this occurrence is counted before
     * the next one is assigned, since its completion ([completionId]) is only written in the batch.
     */
    private suspend fun turnAfter(
        spaceId: String,
        item: Item,
        next: Schedule,
        completionId: String,
        userId: String,
    ): String? {
        val rotation = item.modules.assignment as? Assignment.Rotation ?: return null
        val members = rotationMembers(spaceId)
        val load = if (item.modules.fairTurns) {
            val now = Clock.System.now()
            val pending = Completion(
                completionId, item.id, userId, now,
                effortMinutes = item.modules.effort?.minutes, effortCredited = !item.effortRecorded,
            )
            fairLoad(spaceId, members, item.id, now, pending)
        } else {
            emptyMap()
        }
        return nextTurn(rotation, members, next.date, load)
    }

    /**
     * The item, its completion and the expense of its cost go in one batch, so the history never misses one nor has one
     * too many, and a charge never lands without its completion (ADR 0014). The activity history (#83) gets the
     * completion, with the date and turn a roll-forward moves, and the charge. The item and the members come from the
     * cache the screen's listeners keep, so completing still works offline.
     */
    override suspend fun complete(spaceId: String, itemId: String, next: Schedule?) {
        val userId = auth.requireUser().id
        val before = items(spaceId).document(itemId).get(Source.CACHE)
        val item = checkNotNull(toItem(before)) { "No item $itemId" }
        val expense = item.modules.cost?.let {
            val space = firestore.collection(SPACES).document(spaceId).get(Source.CACHE)
            val members = checkNotNull(space.field<List<String>>("memberIds")) { "No members in $spaceId" }
            itemCostExpense(item, members, today())
        }
        val completion = completions(spaceId).document
        val rotation = item.modules.assignment as? Assignment.Rotation
        val turn = next?.let { turnAfter(spaceId, item, it, completion.id, userId) }
        val charge = firestore.collection(SPACES).document(spaceId).collection(EXPENSES).document
        val batch = firestore.batch()
        batch.updateFields(items(spaceId).document(itemId)) {
            encodeDefaults = false
            if (next != null) {
                FieldPath(MODULES, moduleKey(ModuleType.SCHEDULE)).to(ScheduleDocument.serializer(), scheduleDocument(next))
                // The next occurrence is charged again.
                FieldPath(COST_EXPENSE_ID) to FieldValue.delete
                FieldPath(EFFORT_RECORDED) to FieldValue.delete
                if (turn != null) FieldPath(MODULES, moduleKey(ModuleType.ASSIGNMENT), "assigneeIds") to listOf(turn)
            } else {
                FieldPath(STATUS) to STATUS_DONE
                FieldPath(COMPLETED_BY) to userId
                FieldPath(COMPLETED_AT) to FieldValue.serverTimestamp
                if (expense != null) FieldPath(COST_EXPENSE_ID) to charge.id
                FieldPath(EFFORT_RECORDED) to true
            }
        }
        val entry = CompletionDocument(
            itemId, userId, Timestamp.ServerTimestamp,
            effortMinutes = item.modules.effort?.minutes,
            effortCredited = !item.effortRecorded,
        )
        batch.set(completion, entry) { encodeDefaults = false }
        val moved = if (next == null) {
            emptyMap()
        } else {
            listOfNotNull(
                before.previous<ScheduleDocument>("$MODULES.${moduleKey(ModuleType.SCHEDULE)}"),
                turn?.let { before.previous<List<String>>("$MODULES.${moduleKey(ModuleType.ASSIGNMENT)}.assigneeIds") },
            ).toMap()
        }
        batch.logActivity(
            firestore, spaceId,
            activityDocument(userId, ActivityAction.COMPLETE, ActivityTarget.ITEM, itemId, item.title, moved),
        )
        if (expense != null) {
            batch.set(charge, expenseDocument(spaceId, expense, userId)) { encodeDefaults = false }
            batch.logActivity(
                firestore, spaceId,
                activityDocument(userId, ActivityAction.CREATE, ActivityTarget.EXPENSE, charge.id, expense.title),
            )
        }
        val change = assignmentPushChange(
            itemId,
            rotation,
            turn?.let { rotation?.copy(current = it) } ?: rotation,
            completed = true)
        push.writePushed("Completing item $itemId", spaceId, listOf(change)) { batch.commit() }
    }

    /** Like [complete], the item, the entry in its history and the one in the space's activity go in one batch. */
    override suspend fun reopen(spaceId: String, itemId: String) {
        val userId = auth.requireUser().id
        val before = items(spaceId).document(itemId).get(Source.CACHE)
        val batch = firestore.batch()
        batch.updateFields(items(spaceId).document(itemId)) {
            FieldPath(STATUS) to STATUS_OPEN
            FieldPath(COMPLETED_BY) to FieldValue.delete
            FieldPath(COMPLETED_AT) to FieldValue.delete
            FieldPath(EFFORT_RECORDED) to true
        }
        val entry = CompletionDocument(itemId, userId, Timestamp.ServerTimestamp, ACTION_REOPEN)
        batch.set(completions(spaceId).document, entry) { encodeDefaults = false }
        batch.logActivity(
            firestore, spaceId,
            activityDocument(userId, ActivityAction.REOPEN, ActivityTarget.ITEM, itemId, titleOf(before)),
        )
        push.writePushed("Reopening item $itemId", spaceId, listOf(ItemPushChange(itemId))) { batch.commit() }
    }

    private fun items(spaceId: String) = firestore.collection(SPACES).document(spaceId).collection(ITEMS)

    private fun completions(spaceId: String) = firestore.collection(SPACES).document(spaceId).collection(COMPLETIONS)

    private fun toCompletion(document: DocumentSnapshot): Completion? {
        val itemId = document.field<String>("itemId")
        val completedBy = document.field<String>(COMPLETED_BY)
        val completedAt = document.instant(COMPLETED_AT)
        if (itemId == null || completedBy == null || completedAt == null) {
            Logger.w { "Skipping the malformed completion ${document.id}" }
            return null
        }
        return Completion(
            document.id, itemId, completedBy, completedAt, document.field<String>("action") == ACTION_REOPEN,
            document.field<Int>("effortMinutes")?.takeIf { it in Effort.MINUTES },
            document.field<Boolean>("effortCredited") != false,
        )
    }

    private fun entryPath(entryId: String) = FieldPath(MODULES, moduleKey(ModuleType.CHECKLIST), "entries", entryId)

    /** The dotted path of a checklist entry, as the activity history names the fields it changed. */
    private fun entryKey(entryId: String) = "$MODULES.${moduleKey(ModuleType.CHECKLIST)}.entries.$entryId"

    /**
     * One narrow edit and its entry in the history, in one batch (#83). The entry keeps the [changes] the write makes,
     * read from the item as the cache holds it before the write, and its title as the write leaves it. A description
     * or a checklist entry moves no reminder, so it has no [change] to push.
     */
    private suspend fun update(
        spaceId: String,
        itemId: String,
        changes: (DocumentSnapshot) -> Map<String, String>,
        change: ((before: Assignment?) -> ItemPushChange)? = null,
        title: String? = null,
        fields: FieldsAndValuesUpdateDSL.() -> Unit,
    ) {
        val userId = auth.requireUser().id
        val document = items(spaceId).document(itemId)
        val before = document.get(Source.CACHE)
        val batch = firestore.batch()
        batch.updateFields(document) {
            encodeDefaults = false
            fields()
        }
        batch.logActivity(
            firestore, spaceId,
            activityDocument(
                userId, ActivityAction.EDIT, ActivityTarget.ITEM, itemId, title ?: titleOf(before), changes(before),
            ),
        )
        val what = "A change to item $itemId"
        val pushed = change?.invoke(toItem(before)?.modules?.assignment)
        if (pushed != null) push.writePushed(what, spaceId, listOf(pushed)) { batch.commit() }
        else writeLocally(what) { batch.commit() }
    }

    private fun titleOf(document: DocumentSnapshot): String = document.field<String>("title").orEmpty()

    /** The module of [type] as it was, under its path. */
    private fun DocumentSnapshot.previousModule(type: ModuleType): Pair<String, String> {
        val path = "$MODULES.${moduleKey(type)}"
        return when (type) {
            ModuleType.SCHEDULE -> previous<ScheduleDocument>(path)
            ModuleType.RECURRENCE -> previous<RecurrenceDocument>(path)
            ModuleType.ASSIGNMENT -> previous<AssignmentDocument>(path)
            ModuleType.CHECKLIST -> previous<ChecklistDocument>(path)
            ModuleType.REMINDER -> previous<ReminderDocument>(path)
            ModuleType.COST -> previous<CostDocument>(path)
            ModuleType.EFFORT -> previous<EffortDocument>(path)
        }
    }

    private fun toItem(document: DocumentSnapshot): Item? {
        val modules = document.modulesDocument()
        val stored = StoredItem(
            title = document.field("title"),
            description = document.field("description"),
            details = document.field("details"),
            status = document.field(STATUS),
            createdBy = document.field("createdBy"),
            createdAt = document.instant(CREATED_AT),
            completedBy = document.field(COMPLETED_BY),
            completedAt = document.instant(COMPLETED_AT),
            // Only the keys: Unit decodes from any value, so a module this build does not know still lists.
            moduleKeys = document.field<Map<String, Unit>>(MODULES)?.keys.orEmpty(),
            modules = modules,
            costExpenseId = document.field(COST_EXPENSE_ID),
            effortRecorded = document.field<Boolean>(EFFORT_RECORDED) == true,
        )
        return mapItem(document.id, stored).also {
            if (it == null) Logger.w { "Skipping the malformed item ${document.id}" }
        }
    }

    private companion object {
        const val CREATED_AT = "createdAt"
        const val COMPLETED_AT = "completedAt"
        const val LATEST_COMPLETIONS = 10
    }
}
