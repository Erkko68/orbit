package com.orbit.app.feature.spacehome.items

import com.orbit.app.feature.item.ItemFace
import com.orbit.app.feature.spacehome.ItemFiltersUiState
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlin.time.Instant
import com.orbit.app.domain.model.endOfWeek
import orbit.shared.generated.resources.Res
import orbit.shared.generated.resources.calendar_overdue
import orbit.shared.generated.resources.item_due_today
import orbit.shared.generated.resources.items_due_later
import orbit.shared.generated.resources.items_due_no_date
import orbit.shared.generated.resources.items_due_this_week
import org.jetbrains.compose.resources.StringResource

data class SpaceItemsUiState(
    val filters: ItemFiltersUiState = ItemFiltersUiState(),
    /** The items have not arrived yet. */
    val loading: Boolean = false,
    /** Loading the items failed. Cleared by a retry. */
    val loadFailed: Boolean = false,
    /** The space's items that pass [filters], without the one in [turn]. */
    val items: List<SpaceItem> = emptyList(),
    /** What is the user's to do next. Stays here, done, right after they finish it, so they can undo it. */
    val turn: SpaceItem? = null,
    /** The signed-in user, for the turn card. */
    val userInitials: String = "",
    val userPhotoUrl: String? = null,
    val today: LocalDate? = null,
    /** Completing or reopening an item failed. Cleared by the next attempt. */
    val failed: Boolean = false,
    /** A complete or reopen write is currently in progress. */
    val submitting: Boolean = false,
    /** The Done section is unfolded. */
    val showingDone: Boolean = false,
) {
    val todo: List<SpaceItem> get() = items.filterNot { it.done }

    /** What is to do, by when it is due, soonest first; a group with nothing in it is left out. */
    val todoGroups: List<TodoGroup>
        get() {
            val byWhen = todo.sortedWith(compareBy<SpaceItem, LocalDate?>(nullsLast()) { it.dueDate }.thenBy(nullsFirst()) { it.dueTime })
                .groupBy { it.dueWhen(today) }
            return DueWhen.entries.mapNotNull { due -> byWhen[due]?.let { TodoGroup(due, it) } }
        }
    /** What was finished, the most recent first. */
    val done: List<SpaceItem> get() = items.filter { it.done }.sortedByDescending { it.doneAt }

    val showNothingToDo: Boolean
        get() = !loading && !loadFailed && filters.activeCount == 0 && !isEmpty &&
            todo.isEmpty() && turn?.done != false

    val isEmpty: Boolean get() = items.isEmpty() && turn == null
}

data class SpaceItem(
    val id: String,
    val title: String,
    val done: Boolean = false,
    /** The first line of its description, which plan review shows. */
    val summary: String? = null,
    /** Who has it: its assignees, or everyone when it is anyone's. */
    val faces: List<ItemFace> = emptyList(),
    val dueDate: LocalDate? = null,
    val dueTime: LocalTime? = null,
    val checklist: SpaceItemChecklist? = null,
    val completionId: String? = null,
    /** When it was finished: what orders Done, newest first. */
    val doneAt: Instant? = null,
    val completedOn: LocalDate? = null,
    /** The user may complete or reopen it: it is theirs or no one's, or they plan it (ADR 0022). */
    val canDo: Boolean = true,
    /** The user may change it, such as moving it to another day. */
    val canPlan: Boolean = true,
    val rotating: Boolean = false,
) {
    val rowKey: String get() = completionId?.let { "completion-$it" } ?: id

    /** Still to do and its day has passed: its row says so in its own tone (#293). */
    fun isOverdue(today: LocalDate?): Boolean = !done && today != null && dueDate != null && dueDate < today
}

/** How far along a list is. */
data class SpaceItemChecklist(val done: Int, val total: Int)

/** When something to do is due, as Tasks groups it. */
enum class DueWhen(val label: StringResource) {
    OVERDUE(Res.string.calendar_overdue),
    TODAY(Res.string.item_due_today),
    THIS_WEEK(Res.string.items_due_this_week),
    LATER(Res.string.items_due_later),
    NO_DATE(Res.string.items_due_no_date),
}

data class TodoGroup(val due: DueWhen, val items: List<SpaceItem>)

private fun SpaceItem.dueWhen(today: LocalDate?): DueWhen = when {
    dueDate == null || today == null -> DueWhen.NO_DATE
    dueDate < today -> DueWhen.OVERDUE
    dueDate == today -> DueWhen.TODAY
    dueDate <= endOfWeek(today) -> DueWhen.THIS_WEEK
    else -> DueWhen.LATER
}
