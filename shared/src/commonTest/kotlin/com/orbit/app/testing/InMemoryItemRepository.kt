package com.orbit.app.testing

import com.orbit.app.data.repository.requireUser
import com.orbit.app.domain.model.Assignment
import com.orbit.app.domain.model.AssignmentRecord
import com.orbit.app.domain.model.ChecklistEntry
import com.orbit.app.domain.model.Completion
import com.orbit.app.domain.model.Item
import com.orbit.app.domain.model.ItemStatus
import com.orbit.app.domain.model.Member
import com.orbit.app.domain.model.Module
import com.orbit.app.domain.model.ModuleType
import com.orbit.app.domain.model.NewItem
import com.orbit.app.domain.model.Schedule
import com.orbit.app.domain.repository.AuthRepository
import com.orbit.app.domain.repository.ExpenseRepository
import com.orbit.app.domain.repository.ItemRepository
import com.orbit.app.domain.repository.SpaceRepository
import com.orbit.app.domain.usecase.calculateFairness
import com.orbit.app.domain.usecase.canDecline
import com.orbit.app.domain.usecase.declined
import com.orbit.app.domain.usecase.itemCostExpense
import com.orbit.app.domain.usecase.mustReply
import com.orbit.app.domain.usecase.nextTurn
import com.orbit.app.domain.usecase.recordAfterWrite
import com.orbit.app.domain.usecase.turnLoad
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn

private const val LATEST_COMPLETIONS = 10

/**
 * Items in memory, with ids in creation order across spaces. Completing an item with a cost adds its expense to
 * [ledger], checked against the members of [spaces], as the Firestore batch does (ADR 0014).
 */
class InMemoryItemRepository(
    private val auth: AuthRepository,
    private val ledger: ExpenseRepository? = null,
    private val spaces: SpaceRepository? = null,
) : ItemRepository {
    /** The items of each space, by its id. */
    private val items = MutableStateFlow(emptyMap<String, List<Item>>())

    /** The completions of each space, newest first. */
    private val completions = MutableStateFlow(emptyMap<String, List<Completion>>())
    private var created = 0
    private var createdEntries = 0
    private var createdCompletions = 0

    override fun observeItems(spaceId: String): Flow<List<Item>> = items.map { it[spaceId].orEmpty() }

    override suspend fun create(spaceId: String, item: NewItem): String {
        val id = "item-${++created}"
        val stored = Item(
            id = id,
            title = item.title,
            description = item.description,
            status = ItemStatus.Open,
            createdBy = auth.requireUser().id,
            createdAt = Clock.System.now(),
            modules = item.modules,
            assignmentRecord = item.modules.assignment
                ?.let { recordAfterWrite(null, AssignmentRecord(), it, auth.requireUser().id) } ?: AssignmentRecord(),
        )
        items.update { it + (spaceId to it[spaceId].orEmpty() + stored) }
        return id
    }

    override suspend fun delete(spaceId: String, itemId: String) {
        items.update { all -> all + (spaceId to all[spaceId].orEmpty().filterNot { it.id == itemId }) }
    }

    /** The ids each confirmed removal deleted, in order, so a test sees it was one batch. */
    val proposedDeletions = mutableListOf<List<String>>()

    override suspend fun deleteProposed(spaceId: String, itemIds: List<String>) {
        proposedDeletions += itemIds
        items.update { all -> all + (spaceId to all[spaceId].orEmpty().filterNot { it.id in itemIds }) }
    }

    override suspend fun rename(spaceId: String, itemId: String, title: String) =
        edit(spaceId, itemId) { it.copy(title = title) }

    override suspend fun setDescription(spaceId: String, itemId: String, description: String?) =
        edit(spaceId, itemId) { it.copy(description = description) }


    override suspend fun setModule(spaceId: String, itemId: String, module: Module) {
        val userId = auth.requireUser().id
        edit(spaceId, itemId) {
            val record = if (module is Assignment) {
                recordAfterWrite(it.modules.assignment, it.assignmentRecord, module, userId)
            } else {
                it.assignmentRecord
            }
            it.copy(modules = it.modules.with(module), assignmentRecord = record)
        }
    }

    override suspend fun removeModule(spaceId: String, itemId: String, type: ModuleType) =
        edit(spaceId, itemId) {
            it.copy(
                modules = it.modules.without(type),
                assignmentRecord = if (type == ModuleType.ASSIGNMENT) AssignmentRecord() else it.assignmentRecord,
            )
        }

    /** The users each declined item was announced to, in order, as the push would have told them. */
    val declinesTold = mutableListOf<Pair<String, String>>()

    override suspend fun acceptAssignment(spaceId: String, itemId: String) {
        val userId = auth.requireUser().id
        edit(spaceId, itemId) {
            check(it.mustReply(userId)) { "Item $itemId asks nothing of $userId" }
            it.copy(assignmentRecord = it.assignmentRecord.copy(acceptedBy = it.assignmentRecord.acceptedBy + userId))
        }
    }

    override suspend fun declineAssignment(spaceId: String, itemId: String) {
        val userId = auth.requireUser().id
        val item = items.value[spaceId].orEmpty().first { it.id == itemId }
        check(item.canDecline(userId)) { "Item $itemId cannot be declined by $userId" }
        val assignment = checkNotNull(item.modules.assignment)
        val turn = (assignment as? Assignment.Rotation)?.let { rotation ->
            val members = checkNotNull(spaces) { "A rotation needs the space's members" }.observeMembers(spaceId).first()
            val load = if (item.modules.fairTurns) fairLoad(spaceId, members, itemId, Clock.System.now()) else emptyMap()
            nextTurn(rotation, members, Clock.System.todayIn(TimeZone.currentSystemDefault()), load, declining = true)
                .also { check(it != rotation.current) { "Nobody else can take item $itemId" } }
        }
        val (after, record) = declined(assignment, item.assignmentRecord, userId, turn)
        item.assignmentRecord.assignedBy?.takeIf { it != userId }?.let { declinesTold += itemId to it }
        edit(spaceId, itemId) { it.copy(modules = it.modules.with(after), assignmentRecord = record) }
    }

    private fun fairLoad(spaceId: String, members: List<Member>, itemId: String, now: Instant, pending: Completion? = null) =
        turnLoad(
            calculateFairness(completions.value[spaceId].orEmpty() + listOfNotNull(pending), members.map { it.userId }, now),
            items.value[spaceId].orEmpty(),
            itemId,
        )

    override suspend fun setEntryChecked(spaceId: String, itemId: String, entryId: String, checked: Boolean) =
        editEntry(spaceId, itemId, entryId) { it.copy(checked = checked) }

    override suspend fun addEntry(spaceId: String, itemId: String, text: String, quantity: Int?, order: Int) =
        edit(spaceId, itemId) { item ->
            val checklist = checkNotNull(item.modules.checklist) { "Item $itemId has no checklist" }
            while (checklist.entries.any { it.id == "entry-${createdEntries + 1}" }) createdEntries++
            val entry = ChecklistEntry("entry-${++createdEntries}", text, quantity = quantity, order = order)
            item.copy(modules = item.modules.with(checklist.copy(entries = checklist.entries + entry)))
        }

    override suspend fun updateEntry(spaceId: String, itemId: String, entryId: String, text: String, quantity: Int?) =
        editEntry(spaceId, itemId, entryId) { it.copy(text = text, quantity = quantity) }

    override suspend fun removeEntry(spaceId: String, itemId: String, entryId: String) =
        edit(spaceId, itemId) { item ->
            val checklist = checkNotNull(item.modules.checklist) { "Item $itemId has no checklist" }
            check(checklist.entries.any { it.id == entryId }) { "No entry $entryId" }
            item.copy(modules = item.modules.with(checklist.copy(entries = checklist.entries.filterNot { it.id == entryId })))
        }

    override fun observeCompletions(spaceId: String, itemId: String): Flow<List<Completion>> =
        completions.map { all -> all[spaceId].orEmpty().filter { it.itemId == itemId }.take(LATEST_COMPLETIONS) }

    override fun observeMemberCompletions(spaceId: String, userId: String): Flow<List<Completion>> =
        completions.map { all -> all[spaceId].orEmpty().filter { it.completedBy == userId }.take(LATEST_COMPLETIONS) }

    override fun observeRecentCompletions(spaceId: String, since: Instant): Flow<List<Completion>> =
        completions.map { all -> all[spaceId].orEmpty().filter { it.completedAt >= since } }

    override suspend fun complete(spaceId: String, itemId: String, next: Schedule?) {
        val done = ItemStatus.Done(by = auth.requireUser().id, at = Clock.System.now())
        val item = items.value[spaceId].orEmpty().first { it.id == itemId }
        val expense = item.modules.cost?.let {
            val members = checkNotNull(spaces) { "A cost needs the space's members" }.observeMembers(spaceId).first()
            itemCostExpense(item, members.map { it.userId }, Clock.System.todayIn(TimeZone.currentSystemDefault()))
        }
        val entry = Completion(
            "completion-${++createdCompletions}", itemId, done.by, done.at,
            effortMinutes = item.modules.effort?.minutes, effortCredited = !item.effortRecorded,
        )
        val rotation = item.modules.assignment as? Assignment.Rotation
        val turn = if (next != null && rotation != null) {
            val members = checkNotNull(spaces) { "A rotation needs the space's members" }.observeMembers(spaceId).first()
            val load = if (item.modules.fairTurns) fairLoad(spaceId, members, itemId, done.at, entry) else emptyMap()
            nextTurn(rotation, members, next.date, load)
        } else {
            null
        }
        val charged = expense?.let { checkNotNull(ledger) { "A cost needs a ledger" }.add(spaceId, it) }
        edit(spaceId, itemId) {
            if (next != null) {
                val moved = it.modules.with(next)
                it.copy(
                    modules = if (turn != null && rotation != null) moved.with(rotation.copy(current = turn)) else moved,
                    costExpenseId = null,
                    effortRecorded = false,
                )
            } else {
                it.copy(status = done, costExpenseId = charged ?: it.costExpenseId, effortRecorded = true)
            }
        }
        record(spaceId, entry)
    }

    override suspend fun reopen(spaceId: String, itemId: String) {
        edit(spaceId, itemId) { it.copy(status = ItemStatus.Open, effortRecorded = true) }
        record(spaceId, Completion(
            "completion-${++createdCompletions}", itemId, auth.requireUser().id, Clock.System.now(), reopened = true,
        ))
    }

    private fun record(spaceId: String, entry: Completion) = completions.update { all ->
        all + (spaceId to listOf(entry) + all[spaceId].orEmpty())
    }

    private fun edit(spaceId: String, itemId: String, change: (Item) -> Item) = items.update { all ->
        val space = all[spaceId].orEmpty()
        if (space.none { it.id == itemId }) throw NoSuchElementException("No item $itemId in space $spaceId")
        all + (spaceId to space.map { if (it.id == itemId) change(it) else it })
    }

    private fun editEntry(spaceId: String, itemId: String, entryId: String, change: (ChecklistEntry) -> ChecklistEntry) =
        edit(spaceId, itemId) { item ->
            val checklist = checkNotNull(item.modules.checklist) { "Item $itemId has no checklist" }
            check(checklist.entries.any { it.id == entryId }) { "No entry $entryId" }
            val entries = checklist.entries.map { if (it.id == entryId) change(it) else it }
            item.copy(modules = item.modules.with(checklist.copy(entries = entries)))
        }
}
