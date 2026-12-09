package com.orbit.app.feature.spacehome.calendar

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.orbit.app.core.designsystem.component.OrbitDatePicker
import com.orbit.app.core.designsystem.component.OrbitActionRow
import com.orbit.app.core.designsystem.component.OrbitEmptyState
import com.orbit.app.core.designsystem.component.OrbitErrorState
import com.orbit.app.core.designsystem.component.OrbitErrorText
import com.orbit.app.core.designsystem.component.OrbitFilterChip
import com.orbit.app.core.designsystem.component.OrbitGroup
import com.orbit.app.core.designsystem.component.OrbitLoadingState
import com.orbit.app.core.designsystem.component.OrbitMonth
import com.orbit.app.core.designsystem.component.OrbitSectionHeader
import com.orbit.app.core.designsystem.component.OrbitSheet
import com.orbit.app.core.designsystem.component.OrbitTextButton
import com.orbit.app.core.designsystem.theme.OrbitSpacing
import com.orbit.app.feature.item.ui.itemDueLabel
import com.orbit.app.feature.spacehome.items.SpaceItemRow
import com.orbit.app.feature.spacehome.SpaceItemFilterSheet
import kotlinx.datetime.LocalDate
import orbit.shared.generated.resources.calendar_completed
import orbit.shared.generated.resources.calendar_day_empty_body
import orbit.shared.generated.resources.calendar_day_empty_title
import orbit.shared.generated.resources.ic_add
import orbit.shared.generated.resources.items_filtered_empty
import orbit.shared.generated.resources.space_add_task_row
import orbit.shared.generated.resources.calendar_marked
import orbit.shared.generated.resources.calendar_move_title
import orbit.shared.generated.resources.calendar_next_month
import orbit.shared.generated.resources.calendar_overdue
import orbit.shared.generated.resources.calendar_previous_month
import orbit.shared.generated.resources.close
import orbit.shared.generated.resources.item_action_failed
import orbit.shared.generated.resources.item_due_today
import orbit.shared.generated.resources.items_filters
import orbit.shared.generated.resources.items_filters_active
import orbit.shared.generated.resources.ic_tune
import orbit.shared.generated.resources.load_failed_body
import orbit.shared.generated.resources.Res
import orbit.shared.generated.resources.retry
import orbit.shared.generated.resources.schedule_pick
import orbit.shared.generated.resources.space_agenda_empty_body
import orbit.shared.generated.resources.space_agenda_empty_title
import orbit.shared.generated.resources.space_items_load_failed
import orbit.shared.generated.resources.space_items_loading
import orbit.shared.generated.resources.space_items_open
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/**
 * The Calendar destination under the headline: the month, with the items of the day picked under it, or the list by
 * day to the end of the week, overdue first. The chips switch between them. A row opens its item through [onOpenItem],
 * and its button moves it to another day. Swiping the month changes it, and Today brings back the current one. A past day
 * lists, checked, what was completed on it. [onDayPicked] tells the screen the day its add button creates on, if any.
 */
@Composable
internal fun SpaceCalendarTab(
    spaceId: String,
    onOpenItem: (String) -> Unit,
    onDayPicked: (LocalDate?) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SpaceCalendarViewModel = koinViewModel(key = "calendar-$spaceId") { parametersOf(spaceId) },
    onNewItem: ((LocalDate) -> Unit)? = null,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    // The add button of the screen creates its task on the day picked in the month, and on none from the list.
    LaunchedEffect(state.view, state.selected) {
        onDayPicked(state.selected.takeIf { state.view == CalendarView.MONTH })
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(OrbitSpacing.sm)) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(OrbitSpacing.xs)) {
            for (view in CalendarView.entries) {
                OrbitFilterChip(
                    label = stringResource(view.label),
                    selected = view == state.view,
                    onClick = { viewModel.selectView(view) },
                )
            }
            OrbitFilterChip(
                label = if (state.filters.activeCount == 0) stringResource(Res.string.items_filters)
                else stringResource(Res.string.items_filters_active, state.filters.activeCount),
                selected = state.filters.activeCount > 0,
                onClick = viewModel::openFilters,
                icon = Res.drawable.ic_tune,
            )
            if (state.view == CalendarView.MONTH && state.showToday) {
                OrbitTextButton(stringResource(Res.string.item_due_today), viewModel::goToToday)
            }
        }
        when {
            state.loading -> OrbitLoadingState(stringResource(Res.string.space_items_loading), Modifier.fillMaxWidth())
            state.loadFailed -> OrbitErrorState(
                title = stringResource(Res.string.space_items_load_failed),
                body = stringResource(Res.string.load_failed_body),
                retryText = stringResource(Res.string.retry),
                onRetry = viewModel::retry,
                modifier = Modifier.fillMaxWidth(),
            )

            state.view == CalendarView.MONTH -> Month(state, viewModel, onOpenItem, onNewItem)
            else -> Agenda(state, viewModel, onOpenItem)
        }
        if (state.failed) {
            OrbitErrorText(stringResource(Res.string.item_action_failed))
        }
    }
    SpaceItemFilterSheet(state.filters, viewModel::selectMemberFilter, viewModel::selectKind, viewModel::dismissFilters)
    state.moving?.let { item ->
        OrbitSheet(
            title = stringResource(Res.string.calendar_move_title),
            closeDescription = stringResource(Res.string.close),
            onDismiss = viewModel::cancelMove,
        ) {
            OrbitDatePicker(item.dueDate, stringResource(Res.string.schedule_pick), viewModel::move)
        }
    }
}

@Composable
private fun Month(
    state: SpaceCalendarUiState,
    viewModel: SpaceCalendarViewModel,
    onOpen: (String) -> Unit,
    onNewItem: ((LocalDate) -> Unit)?,
) {
    val month = state.month ?: return
    val selected = state.selected ?: return
    OrbitMonth(
        month = month,
        today = state.today,
        selected = selected,
        marked = state.marked,
        markedLabel = stringResource(Res.string.calendar_marked),
        onSelect = viewModel::selectDay,
        previousLabel = stringResource(Res.string.calendar_previous_month),
        onPrevious = viewModel::previousMonth,
        nextLabel = stringResource(Res.string.calendar_next_month),
        onNext = viewModel::nextMonth,
        modifier = Modifier.fillMaxWidth(),
    )
    Section(itemDueLabel(selected, state.today), state.selectedItems, state, viewModel, onOpen)
    if (state.completed.isNotEmpty()) {
        Section(stringResource(Res.string.calendar_completed), state.completed, state, viewModel, onOpen, done = true)
    }
    if (state.selectedItems.isEmpty() && state.completed.isEmpty()) {
        OrbitEmptyState(
            title = stringResource(Res.string.calendar_day_empty_title),
            body = stringResource(
                if (state.filters.activeCount == 0) Res.string.calendar_day_empty_body else Res.string.items_filtered_empty,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
        if (state.filters.activeCount == 0 && onNewItem != null) {
            OrbitActionRow(
                title = stringResource(Res.string.space_add_task_row),
                icon = Res.drawable.ic_add,
                onClick = { onNewItem(selected) },
                modifier = Modifier.fillMaxWidth(),
                wrapText = true,
            )
        }
    }
}

@Composable
private fun Agenda(state: SpaceCalendarUiState, viewModel: SpaceCalendarViewModel, onOpen: (String) -> Unit) {
    if (state.agendaEmpty) {
        OrbitEmptyState(
            title = stringResource(Res.string.space_agenda_empty_title),
            body = stringResource(Res.string.space_agenda_empty_body),
            modifier = Modifier.fillMaxWidth(),
        )
        return
    }
    if (state.overdue.isNotEmpty()) Section(
        stringResource(Res.string.calendar_overdue),
        state.overdue,
        state,
        viewModel,
        onOpen
    )
    for (day in state.days) {
        Section(itemDueLabel(day.date, state.today), day.items, state, viewModel, onOpen)
    }
}

@Composable
private fun Section(
    title: String,
    items: List<CalendarOccurrence>,
    state: SpaceCalendarUiState,
    viewModel: SpaceCalendarViewModel,
    onOpen: (String) -> Unit,
    done: Boolean = false,
) {
    OrbitSectionHeader(
        title = title,
        modifier = Modifier.fillMaxWidth(),
        count = if (done) items.size.toString() else pluralStringResource(
            Res.plurals.space_items_open,
            items.size,
            items.size
        ),
    )
    OrbitGroup(items, key = { it.key }, modifier = Modifier.fillMaxWidth()) { occurrence ->
        SpaceItemRow(
            item = occurrence.item,
            today = state.today,
            onClick = { onOpen(occurrence.item.id) },
            onDoneChange = { viewModel.complete(occurrence.key) },
            // What was completed on a past day, or a later occurrence of a recurring item, is not this item's own row.
            submitting = state.submitting || !occurrence.canComplete || !occurrence.item.canDo,
            modifier = Modifier.fillMaxWidth(),
            onMove = if (occurrence.canComplete && occurrence.item.canPlan) {
                { viewModel.startMove(occurrence.item.id) }
            } else {
                null
            },
        )
    }
}
