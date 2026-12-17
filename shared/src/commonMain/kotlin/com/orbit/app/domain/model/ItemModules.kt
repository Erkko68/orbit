package com.orbit.app.domain.model

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.toInstant
import kotlin.time.Duration
import kotlin.time.Instant

enum class ModuleType { SCHEDULE, RECURRENCE, ASSIGNMENT, CHECKLIST, REMINDER, COST, EFFORT }

sealed interface Module {
    val type: ModuleType
}

/** At most one module of each type, mirroring the stored `modules` map. */
data class ItemModules(
    val schedule: Schedule? = null,
    val recurrence: Recurrence? = null,
    val assignment: Assignment? = null,
    val checklist: Checklist? = null,
    val reminder: Reminder? = null,
    val cost: Cost? = null,
    val effort: Effort? = null,
) {
    operator fun get(type: ModuleType): Module? = when (type) {
        ModuleType.SCHEDULE -> schedule
        ModuleType.RECURRENCE -> recurrence
        ModuleType.ASSIGNMENT -> assignment
        ModuleType.CHECKLIST -> checklist
        ModuleType.REMINDER -> reminder
        ModuleType.COST -> cost
        ModuleType.EFFORT -> effort
    }

    /** Present modules in card order. */
    val all: List<Module> get() = ModuleType.entries.mapNotNull(::get)

    /** The item is [userId]'s by name, not just because it is anyone's. Backs the "mine" filter. */
    fun isAssignedTo(userId: String): Boolean = assignment?.assigneeIds.orEmpty().contains(userId)

    /**
     * Turns go by effort (ADR 0015): a fair rotation on an item with effort. Without effort, completing it would earn
     * nothing and the member with the least would keep it, so it takes turns in order instead.
     */
    val fairTurns: Boolean get() = (assignment as? Assignment.Rotation)?.fair == true && effort != null

    /** A checklist with something on it: a list, which finishes by ticking its entries (ADR 0008). */
    val hasEntries: Boolean get() = checklist?.entries.orEmpty().isNotEmpty()

    fun with(module: Module): ItemModules = when (module) {
        is Schedule -> copy(schedule = module)
        is Recurrence -> copy(recurrence = module)
        is Assignment -> copy(assignment = module)
        is Checklist -> copy(checklist = module)
        is Reminder -> copy(reminder = module)
        is Cost -> copy(cost = module)
        is Effort -> copy(effort = module)
    }

    /** With [module], or without a module of [type] when it is null. */
    fun set(type: ModuleType, module: Module?): ItemModules = if (module == null) without(type) else with(module)

    fun without(type: ModuleType): ItemModules = when (type) {
        ModuleType.SCHEDULE -> copy(schedule = null)
        ModuleType.RECURRENCE -> copy(recurrence = null)
        ModuleType.ASSIGNMENT -> copy(assignment = null)
        ModuleType.CHECKLIST -> copy(checklist = null)
        ModuleType.REMINDER -> copy(reminder = null)
        ModuleType.COST -> copy(cost = null)
        ModuleType.EFFORT -> copy(effort = null)
    }
}

/** Optional effort credited to whoever completes the item: the [minutes] it takes, as expected (ADR 0029). */
data class Effort(val minutes: Int) : Module {
    override val type get() = ModuleType.EFFORT

    companion object {
        /** What an item can take: from a minute to the most the time wheel holds, 99 h 99 min. */
        val MINUTES = 1..99 * 60 + 99
    }
}

/** Due at a point (`date`, optionally `time`) or within a window (`date` to `endDate`). */
data class Schedule(
    val date: LocalDate,
    val time: LocalTime? = null,
    val endDate: LocalDate? = null,
    val duration: Duration? = null,
) : Module {
    override val type get() = ModuleType.SCHEDULE

    /** An open item is overdue once this is before today. */
    val deadline: LocalDate get() = endDate ?: date

    /** What reminders count back from: the deadline at [time], or at 09:00 without one, in the phone's [zone]. */
    fun dueMoment(zone: TimeZone): Instant = deadline.atTime(time ?: LocalTime(9, 0)).toInstant(zone)
}

/**
 * Repeats the schedule: its date is the current occurrence, and completing the item moves it to the next one
 * (ADR 0011). [until] is the last day an occurrence may fall on. Needs a schedule.
 */
sealed interface Recurrence : Module {
    override val type get() = ModuleType.RECURRENCE

    /** Every how many days, weeks or months: 1 or more. */
    val every: Int
    val until: LocalDate?

    data class Days(override val every: Int, override val until: LocalDate? = null) : Recurrence

    /** On [weekdays] of every [every]th week, counted from the week of the schedule's date (weeks start on Monday). */
    data class Weeks(
        override val every: Int,
        val weekdays: Set<DayOfWeek>,
        override val until: LocalDate? = null,
    ) : Recurrence

    /** On [dayOfMonth] (1 to 31), or the month's last day when it is shorter. */
    data class Months(override val every: Int, val dayOfMonth: Int, override val until: LocalDate? = null) : Recurrence
}

sealed interface Assignment : Module {
    override val type get() = ModuleType.ASSIGNMENT

    /** The members who have it by name: nobody in particular when it is anyone's. */
    val assigneeIds: Set<String>

    /** One or more members. Whoever of them completes it completes it for all of them. */
    data class ToMembers(override val assigneeIds: Set<String>) : Assignment

    data object Anyone : Assignment {
        override val assigneeIds: Set<String> get() = emptySet()
    }

    /**
     * Members take turns (ADR 0015): [order] is the order they follow, at least two members, and [current], one of
     * them, has the item now. Completing a recurring item passes it to the next one in the order who is not away.
     */
    data class Rotation(val order: List<String>, val current: String, val fair: Boolean = false) : Assignment {
        override val assigneeIds: Set<String> get() = setOf(current)
    }
}

data class Checklist(val entries: List<ChecklistEntry>) : Module {
    override val type get() = ModuleType.CHECKLIST
}

data class ChecklistEntry(
    val id: String,
    val text: String,
    val checked: Boolean = false,
    val quantity: Int? = null,
    val order: Int? = null,
)

/** Offsets before the schedule's due moment. */
data class Reminder(val offsets: List<Duration>, val repeat: ReminderRepeat? = null) : Module {
    override val type get() = ModuleType.REMINDER

    /** It reminds of something: with no moment and no repeat it is as good as none. */
    val isSet: Boolean get() = offsets.isNotEmpty() || repeat != null
}

/** After the deadline: elapsed hours, or calendar days at the deadline's local time. */
enum class ReminderRepeat { HOURLY, DAILY }

/**
 * The expense completing the item adds to the ledger, planned on the expense screen (#300): who pays and each share in
 * cents, as an expense stores them, with the custom split's automatic shares ([Expense.customAllocation]).
 */
data class Cost(
    val paidBy: String,
    val split: Map<String, Long>,
    val customAllocation: Map<String, Boolean>? = null,
) : Module {
    override val type get() = ModuleType.COST
    val total: Long get() = split.values.sum()
}
