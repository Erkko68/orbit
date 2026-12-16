package com.orbit.app.feature.spacehome.items

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.orbit.app.core.designsystem.component.OrbitAddButton
import com.orbit.app.core.designsystem.component.OrbitDayLabel
import com.orbit.app.core.designsystem.component.OrbitEmptyState
import com.orbit.app.core.designsystem.component.OrbitErrorState
import com.orbit.app.core.designsystem.component.OrbitErrorText
import com.orbit.app.core.designsystem.component.OrbitFilterButton
import com.orbit.app.core.designsystem.component.OrbitIconButton
import com.orbit.app.core.designsystem.component.OrbitLoadingState
import com.orbit.app.core.designsystem.component.OrbitMonth
import com.orbit.app.core.designsystem.component.OrbitMonthDay
import com.orbit.app.core.designsystem.component.OrbitMonthStatus
import com.orbit.app.core.designsystem.component.OrbitScreen
import com.orbit.app.core.designsystem.component.orbitGroup
import com.orbit.app.core.designsystem.component.orbitItem
import com.orbit.app.core.designsystem.theme.OrbitSpacing
import com.orbit.app.core.shortDateLabel
import com.orbit.app.domain.model.ContextualTip
import com.orbit.app.feature.contextualtip.ContextualTipCard
import com.orbit.app.feature.item.ui.itemDueLabel
import com.orbit.app.feature.spacehome.SpaceItemFilterSheet
import kotlinx.datetime.LocalDate
import orbit.shared.generated.resources.Res
import orbit.shared.generated.resources.calendar_day_empty_body
import orbit.shared.generated.resources.calendar_day_empty_title
import orbit.shared.generated.resources.calendar_day_items
import orbit.shared.generated.resources.calendar_day_done
import orbit.shared.generated.resources.calendar_next_month
import orbit.shared.generated.resources.calendar_previous_month
import orbit.shared.generated.resources.completed_title
import orbit.shared.generated.resources.ic_event
import orbit.shared.generated.resources.ic_history
import orbit.shared.generated.resources.ic_list
import orbit.shared.generated.resources.item_action_failed
import orbit.shared.generated.resources.item_complete
import orbit.shared.generated.resources.item_due_today
import orbit.shared.generated.resources.item_marked_done
import orbit.shared.generated.resources.items_day_late
import orbit.shared.generated.resources.items_due_anytime
import orbit.shared.generated.resources.items_filtered_empty
import orbit.shared.generated.resources.items_filters
import orbit.shared.generated.resources.items_filters_active
import orbit.shared.generated.resources.items_late
import orbit.shared.generated.resources.items_to_do
import orbit.shared.generated.resources.load_failed_body
import orbit.shared.generated.resources.retry
import orbit.shared.generated.resources.space_add_on_day
import orbit.shared.generated.resources.space_items_all_completed
import orbit.shared.generated.resources.space_items_empty_body
import orbit.shared.generated.resources.space_items_empty_title
import orbit.shared.generated.resources.space_items_load_failed
import orbit.shared.generated.resources.space_items_loading
import orbit.shared.generated.resources.space_items_nothing_to_do
import orbit.shared.generated.resources.space_new_task
import orbit.shared.generated.resources.space_read_only_body
import orbit.shared.generated.resources.tasks_show_calendar
import orbit.shared.generated.resources.tasks_show_list
import orbit.shared.generated.resources.undo
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/**
 * The Tasks destination: what is to do, day by day in a list or on a calendar. One row of buttons over both switches
 * between the two, opens the filters, and opens what is completed through [onOpenCompleted]. A row opens in place, and
 * only an open one can be marked as done, with an undo after. The add button starts an item through [onNewItem], on the
 * day picked in the calendar if it is shown.
 */
@Composable
internal fun SpaceItemsTab(
    spaceId: String,
    onOpenItem: (String) -> Unit,
    onNewItem: (LocalDate?) -> Unit,
    onOpenCompleted: () -> Unit,
    viewModel: SpaceItemsViewModel = koinViewModel(key = "items-$spaceId") { parametersOf(spaceId) },
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    DoneNotice(state.justDone.takeUnless { state.archived }, snackbar, viewModel)
    OrbitScreen(
        floatingActionButton = if (state.archived) null else ({
            OrbitAddButton(
                label = state.pickedDay?.let { stringResource(Res.string.space_add_on_day, shortDateLabel(it, state.today)) }
                    ?: stringResource(Res.string.space_new_task),
                onClick = { onNewItem(state.pickedDay) },
            )
        }),
        snackbar = snackbar,
        list = {
            if (state.archived) item(key = "archived") { Text(stringResource(Res.string.space_read_only_body)) }
            item(key = "controls") { Controls(state, viewModel, onOpenCompleted) }
            when {
                state.loading -> item {
                    OrbitLoadingState(stringResource(Res.string.space_items_loading), Modifier.fillMaxWidth())
                }

                state.loadFailed -> item {
                    OrbitErrorState(
                        title = stringResource(Res.string.space_items_load_failed),
                        body = stringResource(Res.string.load_failed_body),
                        retryText = stringResource(Res.string.retry),
                        onRetry = viewModel::retry,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                else -> {
                    if (state.failed) item(key = "failed") { OrbitErrorText(stringResource(Res.string.item_action_failed)) }
                    if (state.onCalendar) calendar(state, viewModel, onOpenItem) else todo(state, viewModel, onOpenItem)
                }
            }
        },
    )
    SpaceItemFilterSheet(
        state.filters, viewModel::selectMemberFilter, viewModel::selectKind, viewModel::selectRange, viewModel::dismissFilters,
    )
}

/** How much there is to do, and the buttons over the list, the most used one first. */
@Composable
private fun Controls(state: SpaceItemsUiState, viewModel: SpaceItemsViewModel, onOpenCompleted: () -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(OrbitSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            if (!state.loading && !state.loadFailed) {
                val count = state.items.size
                Text(pluralStringResource(Res.plurals.items_to_do, count, count), style = MaterialTheme.typography.titleMedium)
                if (state.lateCount > 0) {
                    Text(
                        pluralStringResource(Res.plurals.items_late, state.lateCount, state.lateCount),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
        OrbitIconButton(
            if (state.onCalendar) Res.drawable.ic_list else Res.drawable.ic_event,
            stringResource(if (state.onCalendar) Res.string.tasks_show_list else Res.string.tasks_show_calendar),
            viewModel::switchView,
            raised = true,
        )
        OrbitFilterButton(
            activeCount = state.filters.activeCount,
            contentDescription = if (state.filters.activeCount == 0) stringResource(Res.string.items_filters)
            else stringResource(Res.string.items_filters_active, state.filters.activeCount),
            onClick = viewModel::openFilters,
        )
        OrbitIconButton(Res.drawable.ic_history, stringResource(Res.string.completed_title), onOpenCompleted, raised = true)
    }
}

private fun LazyListScope.todo(state: SpaceItemsUiState, viewModel: SpaceItemsViewModel, onOpenItem: (String) -> Unit) {
    if (state.rotationTurn) item(key = "tip") { ContextualTipCard(ContextualTip.ROTATION, Modifier.padding(top = OrbitSpacing.md)) }
    if (state.items.isEmpty()) {
        item(key = "empty") {
            // Nothing passes the filters, all of them are done, or the space has no items yet.
            val (title, body) = when {
                state.filters.activeCount > 0 -> Res.string.space_items_nothing_to_do to Res.string.items_filtered_empty
                state.hasAny -> Res.string.space_items_nothing_to_do to Res.string.space_items_all_completed
                else -> Res.string.space_items_empty_title to Res.string.space_items_empty_body
            }
            OrbitEmptyState(stringResource(title), stringResource(body), Modifier.fillMaxWidth())
        }
    }
    for ((day, items) in state.days) {
        item(key = "day-$day") { DayLabel(day, state.today, late = items.any { it.isOverdue(state.today) }) }
        orbitGroup(items, key = { it.rowKey }) { TaskRow(it, it.rowKey, state, viewModel, onOpenItem) }
    }
}

/** The month, with the items of the day picked under it. A past day also lists, tinted, what was completed on it. */
private fun LazyListScope.calendar(state: SpaceItemsUiState, viewModel: SpaceItemsViewModel, onOpenItem: (String) -> Unit) {
    val calendar = state.calendar
    item(key = "month") {
        OrbitMonth(
            month = calendar.month,
            today = state.today,
            selected = calendar.selected,
            days = calendar.days.mapValues { (_, summary) ->
                val status = when {
                    summary.late > 0 -> OrbitMonthStatus.Late
                    summary.open > 0 -> OrbitMonthStatus.Open
                    else -> OrbitMonthStatus.Done
                }
                val descriptions = listOfNotNull(
                    pluralStringResource(Res.plurals.calendar_day_items, summary.total, summary.total),
                    if (status == OrbitMonthStatus.Done) stringResource(Res.string.calendar_day_done) else null,
                    if (summary.late > 0) {
                        pluralStringResource(Res.plurals.items_late, summary.late, summary.late)
                    } else null,
                )
                OrbitMonthDay(summary.total, status, descriptions.joinToString())
            },
            onSelect = viewModel::selectDay,
            previousLabel = stringResource(Res.string.calendar_previous_month),
            onPrevious = viewModel::previousMonth,
            nextLabel = stringResource(Res.string.calendar_next_month),
            onNext = viewModel::nextMonth,
            // It glides in and out as the view switches, as the rows do.
            modifier = orbitItem(Modifier.fillMaxWidth().padding(top = OrbitSpacing.sm)),
            todayLabel = stringResource(Res.string.item_due_today),
            todayHighlighted = calendar.isAwayFrom(state.today),
            onToday = viewModel::goToToday,
        )
    }
    item(key = "picked") { DayLabel(calendar.selected, state.today, late = calendar.items.any { it.item.isOverdue(state.today) }) }
    if (calendar.items.isEmpty()) {
        item(key = "empty") {
            OrbitEmptyState(
                title = stringResource(Res.string.calendar_day_empty_title),
                body = stringResource(
                    if (state.filters.activeCount == 0) Res.string.calendar_day_empty_body else Res.string.items_filtered_empty,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
    orbitGroup(calendar.items, key = { it.key }) { TaskRow(it.item, it.key, state, viewModel, onOpenItem) }
}

/** The day of the rows under it, "Any time" without one, said to be [late] when something on it is still to do. */
@Composable
private fun DayLabel(day: LocalDate?, today: LocalDate?, late: Boolean) {
    val label = day?.let { itemDueLabel(it, today) } ?: stringResource(Res.string.items_due_anytime)
    OrbitDayLabel(
        if (late) stringResource(Res.string.items_day_late, label) else label,
        Modifier.fillMaxWidth(),
        strong = day == today,
        overdue = late,
    )
}

@Composable
private fun TaskRow(item: SpaceItem, key: String, state: SpaceItemsUiState, viewModel: SpaceItemsViewModel, onOpenItem: (String) -> Unit) {
    SpaceItemRow(
        item = item,
        label = spaceItemLabel(item, state.today, sayDay = false),
        expanded = state.openRow == key,
        onToggle = { viewModel.toggleRow(key) },
        onOpen = { onOpenItem(item.id) },
        action = stringResource(Res.string.item_complete).takeIf { item.canDo && !item.done },
        onAction = { viewModel.complete(item.id) },
        actionEnabled = !state.submitting,
        modifier = Modifier.fillMaxWidth(),
    )
}

/** Says that an item was marked as done, with an undo when it can be taken back. */
@Composable
private fun DoneNotice(done: JustDone?, snackbar: SnackbarHostState, viewModel: SpaceItemsViewModel) {
    val message = stringResource(Res.string.item_marked_done)
    val undo = stringResource(Res.string.undo)
    LaunchedEffect(done) {
        if (done == null) return@LaunchedEffect
        val result = snackbar.showSnackbar(message, undo.takeIf { done.canUndo }, duration = SnackbarDuration.Short)
        if (result == SnackbarResult.ActionPerformed) viewModel.undo() else viewModel.dismissNotice()
    }
}
