package com.orbit.app.data.mapper

import co.touchlab.kermit.Logger
import com.orbit.app.domain.model.AdjustedProposal
import com.orbit.app.domain.model.Assignment
import com.orbit.app.domain.model.AssistantError
import com.orbit.app.domain.model.AssistantException
import com.orbit.app.domain.model.Checklist
import com.orbit.app.domain.model.Cost
import com.orbit.app.domain.model.ChecklistEntry
import com.orbit.app.domain.model.Effort
import com.orbit.app.domain.model.ItemModules
import com.orbit.app.domain.model.NewItem
import com.orbit.app.domain.model.Plan
import com.orbit.app.domain.model.Proposal
import com.orbit.app.domain.model.Recurrence
import com.orbit.app.domain.model.Reminder
import com.orbit.app.domain.model.SPACE_ACCENT_COUNT
import com.orbit.app.domain.model.Schedule
import com.orbit.app.domain.model.SpaceProposal
import com.orbit.app.domain.model.validateItem
import com.orbit.app.domain.usecase.splitEqually
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.isoDayNumber
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlin.time.Duration.Companion.minutes

/** The strict default: a field the types do not know, such as an unknown module, makes the proposal unreadable. */
private val strict = Json

/**
 * The proposals in [plan] that the app can show (#65), each read on its own and checked with [validateItem], as
 * manual input is: one that is not is dropped and logged. [members] are the uids behind the handles (`m1` first). A
 * plan in a version this app does not read, or with a space that is not one, could be misread, so it is not used.
 */
internal fun planOf(plan: JsonObject, members: List<String>): Plan {
    val version = (plan["version"] as? JsonPrimitive)?.intOrNull
    val items = plan["items"] as? JsonArray
    if (version != PLAN_VERSION || items == null) throw AssistantException(AssistantError.UNAVAILABLE)
    val space = plan["space"]?.let { element ->
        decoded(SpaceProposalDocument.serializer(), element)
            ?.takeIf { it.name.isNotBlank() && it.accent in 0 until SPACE_ACCENT_COUNT }
            ?.let { SpaceProposal(it.name.trim(), it.accent) }
            ?: throw AssistantException(AssistantError.UNAVAILABLE)
    }
    return Plan(space, items.mapIndexedNotNull { index, element -> itemOf(index, element, members) })
}

/**
 * The items a quick add proposes (#93), read and checked like a plan's. A cost is split equally between [members], and
 * paid by the member it names or else by the user, the first of [members]. An answer in a version this app does not
 * read is not used.
 */
internal fun quickAddOf(answer: JsonObject, members: List<String>): List<NewItem> {
    val version = (answer["version"] as? JsonPrimitive)?.intOrNull
    val items = answer["items"] as? JsonArray
    if (version != QUICK_ADD_VERSION || items == null) throw AssistantException(AssistantError.UNAVAILABLE)
    return items.mapIndexedNotNull { index, element ->
        val proposal = decoded(QuickAddProposalDocument.serializer(), element)
        if (proposal == null) {
            Logger.w { "Dropped proposal $index of the quick add: not one of version $QUICK_ADD_VERSION" }
            return@mapIndexedNotNull null
        }
        val cost = proposal.cost
        if (cost != null && cost.amountCents <= 0) {
            Logger.w { "Dropped proposal $index of the quick add: a cost of nothing" }
            return@mapIndexedNotNull null
        }
        // A handle the request did not name stays as it is, so validateItem finds it is not a member.
        val payer = cost?.paidBy?.let { memberOf(it, members) ?: it } ?: members.first()
        itemOf(index, proposal.item, members, cost?.let { Cost(payer, splitEqually(it.amountCents, members)) }, "quick add")
    }
}

/**
 * The plan after an adjustment (#88), each item read and checked like a plan's. [sent] are the proposals the request
 * sent, in the order of their handles (`p1` first). A proposal kept as it was, or whose new item the app cannot read,
 * comes back as it was sent, with its own ids and anything the schema has no field for, such as a cost. An answer in a
 * version this app does not read is not used.
 */
internal fun adjustedOf(answer: JsonObject, members: List<String>, sent: List<Proposal>): List<AdjustedProposal> {
    val version = (answer["version"] as? JsonPrimitive)?.intOrNull
    val items = answer["items"] as? JsonArray
    if (version != ADJUSTMENT_VERSION || items == null) throw AssistantException(AssistantError.UNAVAILABLE)
    return items.mapIndexedNotNull { index, element ->
        val entry = decoded(AdjustedEntryDocument.serializer(), element)
        val old = entry?.from?.removePrefix("p")?.toIntOrNull()?.let { sent.getOrNull(it - 1) }
        val item = entry?.let { itemOf(index, it.item, members, source = "adjustment") }
        when {
            old == null -> item?.let { AdjustedProposal(null, it) }
            item == null || item == asProposed(old.item, members) -> AdjustedProposal(old.id, old.item)
            else -> AdjustedProposal(old.id, item.copy(modules = item.modules.copy(cost = old.item.modules.cost)))
        }
    }
}

/** [item] as the server would send it back unchanged, so a proposal kept as it was compares equal. */
private fun asProposed(item: NewItem, members: List<String>): NewItem? =
    itemOf(-1, strict.encodeToJsonElement(ItemProposalDocument.serializer(), proposalDocument(item, members)), members)

/**
 * [item] as `item.v1.json`, each member as its handle in [members] (`m1` first), for the assistant to change (#88). What
 * the schema has no field for (a cost, a repeating reminder) stays on the phone, and so does a member who is not in
 * [members]. A rotation starts from whoever has it now.
 */
internal fun proposalDocument(item: NewItem, members: List<String>): ItemProposalDocument {
    fun handles(ids: Collection<String>) = ids.mapNotNull { id -> members.indexOf(id).takeIf { it >= 0 }?.let { "m${it + 1}" } }
    val modules = item.modules
    return ItemProposalDocument(
        title = item.title,
        description = item.description,
        modules = ProposedModulesDocument(
            schedule = modules.schedule?.let {
                ProposedScheduleDocument(
                    it.date.toString(), it.time?.toString(), it.endDate?.toString(), it.duration?.inWholeMinutes?.toInt(),
                )
            },
            recurrence = modules.recurrence?.let(::proposedRecurrence),
            assignment = when (val assignment = modules.assignment) {
                null -> null
                is Assignment.ToMembers -> ProposedAssignmentDocument("member", assignees = handles(assignment.assigneeIds))
                is Assignment.Rotation -> {
                    val order = assignment.order
                    val now = order.indexOf(assignment.current).coerceAtLeast(0)
                    ProposedAssignmentDocument("rotation", order = handles(order.drop(now) + order.take(now)))
                }
                Assignment.Anyone -> ProposedAssignmentDocument("anyone")
            },
            checklist = modules.checklist?.entries?.takeIf { it.isNotEmpty() }?.let { entries ->
                ProposedChecklistDocument(entries.map { ProposedEntryDocument(it.text, it.quantity) })
            },
            reminder = modules.reminder?.offsets?.takeIf { it.isNotEmpty() }?.let { offsets ->
                ProposedReminderDocument(offsets.map { it.inWholeMinutes.toInt() })
            },
            effort = modules.effort?.let { ProposedEffortDocument(it.minutes) },
        ),
    )
}

private fun proposedRecurrence(recurrence: Recurrence) = when (recurrence) {
    is Recurrence.Days -> ProposedRecurrenceDocument("day", recurrence.every, until = recurrence.until?.toString())
    is Recurrence.Weeks -> ProposedRecurrenceDocument(
        "week", recurrence.every, weekdays = recurrence.weekdays.map { it.isoDayNumber }.sorted(),
        until = recurrence.until?.toString(),
    )
    is Recurrence.Months -> ProposedRecurrenceDocument(
        "month", recurrence.every, dayOfMonth = recurrence.dayOfMonth, until = recurrence.until?.toString(),
    )
}

private fun itemOf(
    index: Int,
    element: JsonElement,
    members: List<String>,
    cost: Cost? = null,
    source: String = "plan",
): NewItem? {
    val document = decoded(ItemProposalDocument.serializer(), element)
    val modules = document?.let { modulesOf(it.modules, members) }?.copy(cost = cost)
    if (document == null || modules == null) {
        Logger.w { "Dropped proposal $index of the $source: not an item of version $PLAN_VERSION" }
        return null
    }
    val errors = validateItem(document.title, modules, members)
    if (errors.isNotEmpty()) {
        Logger.w { "Dropped proposal $index of the $source: $errors" }
        return null
    }
    return NewItem(document.title.trim(), document.description?.trim()?.ifEmpty { null }, modules)
}

private fun <T> decoded(deserializer: DeserializationStrategy<T>, element: JsonElement): T? = try {
    strict.decodeFromJsonElement(deserializer, element)
} catch (_: SerializationException) {
    null
} catch (_: IllegalArgumentException) {
    null
}

/** The modules in the app's types, or null when one cannot be read as one: a date off the calendar, an unknown unit. */
private fun modulesOf(document: ProposedModulesDocument, members: List<String>): ItemModules? = try {
    ItemModules(
        schedule = document.schedule?.let { schedule ->
            Schedule(
                date = LocalDate.parse(schedule.date),
                time = schedule.time?.let(LocalTime::parse),
                endDate = schedule.endDate?.let(LocalDate::parse),
                duration = schedule.durationMinutes?.minutes,
            )
        },
        recurrence = document.recurrence?.let(::recurrenceOf),
        assignment = document.assignment?.let { assignmentOf(it, members) },
        checklist = document.checklist?.let { checklist ->
            require(checklist.entries.isNotEmpty())
            Checklist(
                checklist.entries.mapIndexed { order, entry ->
                    ChecklistEntry("entry-$order", entry.text.trim(), quantity = entry.quantity, order = order)
                },
            )
        },
        reminder = document.reminder?.let { Reminder(it.offsetsMinutes.map { offset -> offset.minutes }) },
        effort = document.effort?.let { Effort(it.minutes) },
    )
} catch (_: IllegalArgumentException) {
    null
}

private fun recurrenceOf(document: ProposedRecurrenceDocument): Recurrence {
    val until = document.until?.let(LocalDate::parse)
    return when (document.unit) {
        "day" -> Recurrence.Days(document.every, until)
        "week" -> Recurrence.Weeks(document.every, document.weekdays.orEmpty().map(::DayOfWeek).toSet(), until)
        "month" -> Recurrence.Months(document.every, document.dayOfMonth ?: 0, until)
        else -> throw IllegalArgumentException("Unknown recurrence unit ${document.unit}")
    }
}

/** A handle the request did not name stays as it is, so [validateItem] finds it is not a member. */
private fun assignmentOf(document: ProposedAssignmentDocument, members: List<String>): Assignment = when (document.mode) {
    "member" -> {
        require(document.assignees.isNotEmpty())
        Assignment.ToMembers(document.assignees.map { handle -> memberOf(handle, members) ?: handle }.toSet())
    }
    // Unlike a rotation someone has since left, a proposed one only takes turns among the members it was asked about.
    "rotation" -> {
        val order = document.order.map { handle -> requireNotNull(memberOf(handle, members)) { "$handle is not in the space" } }
        require(order.size >= 2 && order.distinct() == order) { "A rotation takes turns among two or more members" }
        Assignment.Rotation(order, current = order.first())
    }
    "anyone" -> Assignment.Anyone.also { require(document.assignees.isEmpty()) }
    else -> throw IllegalArgumentException("Unknown assignment mode ${document.mode}")
}

private fun memberOf(handle: String, members: List<String>): String? =
    handle.removePrefix("m").takeIf { handle.startsWith("m") }?.toIntOrNull()?.let { members.getOrNull(it - 1) }
