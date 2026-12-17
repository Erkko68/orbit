package com.orbit.app.feature.item

import com.orbit.app.core.navigation.encodePlannedCost
import com.orbit.app.domain.model.Assignment
import com.orbit.app.domain.model.AssignmentRecord
import com.orbit.app.domain.model.ChecklistEntry
import com.orbit.app.domain.model.Cost
import com.orbit.app.domain.model.DEFAULT_CURRENCY
import com.orbit.app.domain.model.Effort
import com.orbit.app.domain.model.ItemModules
import com.orbit.app.domain.model.ItemStatus
import com.orbit.app.domain.model.Member
import com.orbit.app.domain.model.Permissions
import com.orbit.app.domain.model.Recurrence
import com.orbit.app.domain.model.Reminder
import com.orbit.app.domain.model.ReminderRepeat
import com.orbit.app.domain.model.Schedule
import com.orbit.app.domain.model.costErrors
import com.orbit.app.domain.model.roleOf
import com.orbit.app.domain.usecase.canDecline
import com.orbit.app.domain.usecase.mustReply
import com.orbit.app.domain.usecase.scheduleWarnings
import com.orbit.app.feature.item.assignment.AssignmentDraft
import com.orbit.app.feature.item.checklist.ChecklistDraft
import com.orbit.app.feature.item.effort.EffortDraft
import com.orbit.app.feature.item.reminder.ReminderDraft
import com.orbit.app.feature.item.schedule.ScheduleDraft
import kotlin.time.Duration

/** Someone who can have the item, with their place in the space, which gives them a colour and a shape. */
data class ItemFace(val id: String, val name: String, val index: Int, val photoUrl: String?)

/** These members in the order of the space, which is their place in it. */
internal fun List<Member>.faces(): List<ItemFace> =
    mapIndexed { index, member -> ItemFace(member.userId, member.displayName, index, member.photoUrl) }

/**
 * Immutable state of the Item screen, the same for every item: its title, its description and the modules it has, or
 * a new item, which keeps all of that here until the user creates it.
 */
data class ItemUiState(
    val archived: Boolean = false,
    /** Opened from the add button, and not written yet. */
    val isNew: Boolean = false,
    /** A proposal of the assistant's plan (#75): Done gives it back to the plan, and delete takes it out. */
    val proposing: Boolean = false,
    /** The item can plan a cost: not in a space that does not exist yet, which has no ledger. */
    val costShown: Boolean = true,
    /** The new item was written, so the screen closes. */
    val created: Boolean = false,
    val title: String = "",
    /** The title as typed, until it is saved. */
    val titleDraft: String? = null,
    val createdBy: String? = null,
    /** The reminders being edited in the sheet, while it is open. */
    val reminderDraft: ReminderDraft? = null,
    /** The effort being edited in the sheet, while it is open. */
    val effortDraft: EffortDraft? = null,
    /** The sheet that confirms deleting the item is showing. */
    val confirmingDelete: Boolean = false,
    /** The item is gone, so the screen closes. */
    val deleted: Boolean = false,
    val description: String? = null,
    /** The description as typed, until it is saved. */
    val descriptionDraft: String? = null,
    val status: ItemStatus = ItemStatus.Open,
    /** This occurrence's cost is in the ledger already, so completing it again adds nothing. */
    val costCharged: Boolean = false,
    val modules: ItemModules = ItemModules(),
    val loading: Boolean = true,
    val loadFailed: Boolean = false,
    val notFound: Boolean = false,
    val failed: Boolean = false,
    val submitting: Boolean = false,
    val spaceName: String? = null,
    /** The space's currency, which the cost is in. */
    val currency: String = DEFAULT_CURRENCY,
    val memberNames: Map<String, String> = emptyMap(),
    val members: List<Member> = emptyList(),
    val currentUserId: String? = null,
    /** Who assigned the item and how its assignees answered (ADR 0026). */
    val assignmentRecord: AssignmentRecord = AssignmentRecord(),
    /** What the user may do in the space (ADR 0022). Nothing until the space and its members load. */
    val may: Permissions = Permissions().forRole(null),
    /** The schedule being edited, while its sheet is open. */
    val scheduleDraft: ScheduleDraft? = null,
    /** A reminder was just added, so notifications get allowed. */
    val askNotifications: Boolean = false,
    /** Whether the sheet that picks who has the item is open. */
    val assignmentDraft: AssignmentDraft? = null,
    /** What the checklist keeps on the screen: the entry being typed or edited and the ones just ticked. */
    val checklistDraft: ChecklistDraft = ChecklistDraft(),
) {
    val pickingMember: Boolean get() = assignmentDraft != null
    val canSaveAssignment: Boolean get() = canSubmit && pickingMember
    val canToggleRotation: Boolean get() = canSubmit && (pickingRotation != null || memberFaces.size >= 2)
    /** Turns by effort need the item's effort (ADR 0015), so the switch waits for it and shows off without it. */
    val canSetFairRotation: Boolean get() = canSubmit && assignsOthers && pickingRotation != null && effort != null
    val pickingFairRotation: Boolean get() = pickingRotation?.fair == true && effort != null

    /** Values shown by Who while its draft is open; the task row still shows the confirmed assignment. */
    val pickingAssignment: Assignment? get() = assignmentDraft?.assignment
    val pickingAssigneeIds: Set<String> get() = pickingAssignment?.assigneeIds.orEmpty()
    val pickingAnyone: Boolean get() = pickingAssignment == Assignment.Anyone
    val pickingRotation: Assignment.Rotation? get() = pickingAssignment as? Assignment.Rotation
    val pickingRotationFaces: List<ItemFace>
        get() = pickingRotation?.order.orEmpty().mapNotNull { id -> memberFaces.firstOrNull { it.id == id } }
    val pickingOutsideRotationFaces: List<ItemFace>
        get() = memberFaces.filter { face -> pickingRotation?.order?.contains(face.id) == false }

    val isDone: Boolean get() = status is ItemStatus.Done

    /** There is an item to show. */
    val loaded: Boolean get() = !loading && !loadFailed && !notFound

    /**
     * The user plans this item, so everything on it changes: they plan for everyone, or it is theirs because they
     * create it or created it (ADR 0022). The rule of `Item.editableBy`.
     */
    val plans: Boolean get() = !archived && (isNew || may.plan || (createdBy != null && createdBy == currentUserId))

    /** The user does it, completing or reopening it and ticking or adding to its checklist: they plan it, or it is theirs or no one's. */
    val does: Boolean get() = !archived && (plans || assignment == null || isAnyones || currentUserId in assigneeIds)

    /** The screen can be used: a sheet can open, or a change be kept. A new item fills in in any order. */
    val canEdit: Boolean get() = loaded && plans
    val canSubmit: Boolean get() = canEdit && !submitting
    val canDo: Boolean get() = loaded && does && !submitting

    /** A new item is written once it has a name. */
    val canCreate: Boolean get() = !archived && isNew && shownTitle.isNotBlank() && !submitting

    /** Mark done shows on a written item without entries: a checklist finishes by itself (ADR 0008). */
    val showsDone: Boolean get() = !archived && !isNew && loaded && !hasEntries
    val canSaveSchedule: Boolean get() = canSubmit && scheduleDraft?.schedule != null
    val canSaveChecklist: Boolean get() = canSubmit && checklistDraft.canSaveEntry

    val cost: Cost? get() = modules.cost
    val effort: Effort? get() = modules.effort
    val editingEffort: Boolean get() = effortDraft != null
    val canSaveEffort: Boolean get() = canSubmit && effortDraft?.canSave == true

    /** The cost would charge someone who left: it is fixed on its screen before the item can be done. */
    val costInvalid: Boolean
        get() = !costCharged && members.isNotEmpty() && costErrors(title, cost, memberNames.keys).isNotEmpty()
    val canComplete: Boolean get() = canDo && !costInvalid

    /** A cost is an expense to come, so planning one needs the right to add expenses too. */
    val canPlanCost: Boolean get() = canEdit && may.expenses

    /** What the expense screen plans from: a new item's cost as it stands. A written item's, it reads itself. */
    val draftCost: String get() = if (isNew) encodePlannedCost(cost) else ""

    /** What the description field shows while it is typed, and after. */
    val shownDescription: String get() = descriptionDraft?.takeUnless { archived } ?: description.orEmpty()

    val assignment: Assignment? get() = modules.assignment
    val schedule: Schedule? get() = modules.schedule
    val recurrence: Recurrence? get() = modules.recurrence
    val reminder: Reminder? get() = modules.reminder
    val editedReminder: Reminder? get() = reminderDraft?.reminder ?: reminder
    val reminderOffsets: List<Duration> get() = editedReminder?.offsets.orEmpty()
    val reminderRepeat: ReminderRepeat? get() = editedReminder?.repeat

    /** The sheet that lists the reminders is showing. */
    val editingReminder: Boolean get() = reminderDraft != null

    /** That sheet is on its page that adds one. */
    val addingReminder: Boolean get() = reminderDraft?.adding == true

    /** The reminder sheet is open on something that can be changed. */
    val canEditReminder: Boolean get() = canSubmit && reminderDraft != null && showsReminder
    val canAddCustomReminder: Boolean get() = canSubmit && reminderDraft?.canAddCustom == true

    /** The usual moments the reminder does not have yet. */
    val reminderChoices: List<Duration> get() = ReminderDraft.of(editedReminder).choices

    /** A reminder counts back from a date, so its row shows once the item has one. */
    val showsReminder: Boolean get() = schedule != null

    /** Advisory planning problems never change canCreate/canSave or the rotation's fallback. */
    val planningWarnings
        get() = scheduleWarnings(
            ItemModules(schedule = schedule, assignment = assignment, reminder = reminder), members,
        )

    /** Preview before Save, including when a new date makes an existing rotation unavailable. */
    val editorPlanningWarnings
        get() = scheduleWarnings(
            ItemModules(
                schedule = if (scheduleDraft != null) scheduleDraft.schedule else schedule,
                assignment = if (assignmentDraft != null) assignmentDraft.assignment else assignment,
                reminder = if (reminderDraft != null) reminderDraft.toReminder() else reminder,
            ),
            members,
        )

    /** What the name field shows while it is typed, and after. */
    val shownTitle: String get() = titleDraft?.takeUnless { archived } ?: title

    /**
     * The rule of `firestore.rules`: its creator, or someone who manages the space. Until it is written there is nothing
     * to delete, except a proposal, which leaves the plan.
     */
    val canDelete: Boolean
        get() = !archived && (proposing || !isNew && currentUserId != null && (
                createdBy == currentUserId || members.roleOf(currentUserId)?.managesSpace == true
                ))

    val memberFaces: List<ItemFace> get() = members.faces()

    /** Who has the item by name. */
    val assigneeIds: Set<String> get() = assignment?.assigneeIds.orEmpty()

    /** Who shows as having it: everyone when it is anyone's, nobody until it is someone's. */
    val assigneeFaces: List<ItemFace>
        get() = if (isAnyones) memberFaces else memberFaces.filter { it.id in assigneeIds }

    val isAnyones: Boolean get() = assignment == Assignment.Anyone

    /** Someone else gave the user the item and they have not answered: Accept and Decline show (ADR 0026). */
    val mustReply: Boolean
        get() = loaded && !isNew && currentUserId?.let { assignmentRecord.mustReply(assignment, it) } == true

    /** The user may refuse the item: it came from someone else, or it is their turn in a rotation. */
    val canDecline: Boolean
        get() = loaded && !isNew && currentUserId?.let { assignmentRecord.canDecline(assignment, it) } == true

    /** The card with Accept and Decline shows while there is something to answer and the item is still to do. */
    val showsReply: Boolean get() = !archived && (mustReply || canDecline) && !isDone

    /** Answering is one write at a time. */
    val canReply: Boolean get() = !submitting && showsReply

    /** Who gave the user the item, as the members' names say; null when nobody is known. */
    val assignerName: String? get() = assignmentRecord.assignedBy?.let(memberNames::get)

    /** Members who declined the item and were not given it again, as their names. */
    val declinedNames: List<String> get() = assignmentRecord.declinedBy.mapNotNull(memberNames::get)

    /** The user gives items to anyone, takes turns and makes them anyone's; without planning for everyone, only to themselves. */
    val assignsOthers: Boolean get() = may.plan

    /** Who the Who sheet lists. */
    val pickableFaces: List<ItemFace>
        get() = if (assignsOthers) memberFaces else memberFaces.filter { it.id == currentUserId }

    /** The members take turns (ADR 0015). */
    val rotation: Assignment.Rotation? get() = assignment as? Assignment.Rotation

    val entries: List<ChecklistEntry> get() = modules.checklist?.entries.orEmpty()

    val hasEntries: Boolean get() = entries.isNotEmpty()

    /** One list, what is left first. An entry just ticked keeps its place for a moment. */
    val shownEntries: List<ChecklistEntry> get() = checklistDraft.shown(entries)

    val checkedCount: Int get() = entries.count { it.checked }
    val entryCount: Int get() = entries.size

    /** Not while a write runs: the field is cleared on adding, and a refused entry would be lost. */
    val canAddEntry: Boolean get() = loaded && does && !submitting && checklistDraft.newEntry.isNotBlank()
}
