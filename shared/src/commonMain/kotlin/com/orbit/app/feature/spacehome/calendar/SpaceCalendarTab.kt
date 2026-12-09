package com.orbit.app.feature.spacehome.calendar

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.orbit.app.core.designsystem.component.OrbitActionRow
import com.orbit.app.core.designsystem.component.OrbitAgendaRow
import com.orbit.app.core.designsystem.component.OrbitEmptyState
import com.orbit.app.core.designsystem.component.OrbitErrorState
import com.orbit.app.core.designsystem.component.OrbitFilterButton
import com.orbit.app.core.designsystem.component.OrbitGroup
import com.orbit.app.core.designsystem.component.OrbitLoadingState
import com.orbit.app.core.designsystem.component.OrbitMonth
import com.orbit.app.core.designsystem.component.OrbitSectionHeader
import com.orbit.app.core.designsystem.component.OrbitSegmentedButtons
import com.orbit.app.core.designsystem.theme.OrbitSpacing
import com.orbit.app.feature.item.ui.face
import com.orbit.app.feature.item.ui.itemDueLabel
import com.orbit.app.feature.spacehome.SpaceItemFilterSheet
import com.orbit.app.feature.spacehome.items.SpaceItem
import kotlinx.datetime.LocalDate
import orbit.shared.generated.resources.Res
import orbit.shared.generated.resources.calendar_all_day
import orbit.shared.generated.resources.calendar_completed
import orbit.shared.generated.resources.calendar_day_empty_body
import orbit.shared.generated.resources.calendar_day_empty_title
import orbit.shared.generated.resources.calendar_marked
import orbit.shared.generated.resources.calendar_next_month
import orbit.shared.generated.resources.calendar_overdue
import orbit.shared.generated.resources.calendar_previous_month
import orbit.shared.generated.resources.ic_add
import orbit.shared.generated.resources.item_due_today
import orbit.shared.generated.resources.items_filtered_empty
import orbit.shared.generated.resources.items_filters
import orbit.shared.generated.resources.items_filters_active
import orbit.shared.generated.resources.load_failed_body
import orbit.shared.generated.resources.retry
import orbit.shared.generated.resources.space_add_task_row
import orbit.shared.generated.resources.space_agenda_empty_body
import orbit.shared.generated.resources.space_agenda_empty_title
import orbit.shared.generated.resources.space_item_entry_count
import orbit.shared.generated.resources.space_items_done
import orbit.shared.generated.resources.space_items_load_failed
import orbit.shared.generated.resources.space_items_loading
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/**
 * The Calendar destination under the headline: the month, with the items of the day picked under it, or the list by
 * day to the end of the week, overdue first. A two-way switch picks between them, and one button opens the filters. A
 * row only opens its item through [onOpenItem]: completing or moving it happens there, never by a tap on the calendar.
 * Swiping the month changes it, and Today brings back the current one. A past day lists, ticked, what was completed on
 * it. [onDayPicked] tells the screen the day its add button creates on, if any.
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
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(OrbitSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OrbitSegmentedButtons(
                options = CalendarView.entries.map { stringResource(it.label) },
                selectedIndex = state.view.ordinal,
                onSelect = { viewModel.selectView(CalendarView.entries[it]) },
                modifier = Modifier.weight(1f),
            )
            OrbitFilterButton(
                activeCount = state.filters.activeCount,
                contentDescription = if (state.filters.activeCount == 0) stringResource(Res.string.items_filters)
                else stringResource(Res.string.items_filters_active, state.filters.activeCount),
                onClick = viewModel::openFilters,
            )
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
            else -> Agenda(state, onOpenItem)
        }
    }
    SpaceItemFilterSheet(state.filters, viewModel::selectMemberFilter, viewModel::selectKind, viewModel::dismissFilters)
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
        todayLabel = if (state.showToday) stringResource(Res.string.item_due_today) else null,
        onToday = viewModel::goToToday,
    )
    if (state.selectedItems.isNotEmpty()) {
        Section(itemDueLabel(selected, state.today), state.selectedItems, state, onOpen)
    }
    if (state.completed.isNotEmpty()) {
        Section(stringResource(Res.string.calendar_completed), state.completed, state, onOpen)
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
private fun Agenda(state: SpaceCalendarUiState, onOpen: (String) -> Unit) {
    if (state.agendaEmpty) {
        OrbitEmptyState(
            title = stringResource(Res.string.space_agenda_empty_title),
            body = stringResource(Res.string.space_agenda_empty_body),
            modifier = Modifier.fillMaxWidth(),
        )
        return
    }
    if (state.overdue.isNotEmpty()) {
        Section(stringResource(Res.string.calendar_overdue), state.overdue, state, onOpen, showDate = true)
    }
    for (day in state.days) {
        Section(itemDueLabel(day.date, state.today), day.items, state, onOpen)
    }
}

/** A day's items under its name and how many there are. Overdue ones say their date, as the header does not. */
@Composable
private fun Section(
    title: String,
    items: List<CalendarOccurrence>,
    state: SpaceCalendarUiState,
    onOpen: (String) -> Unit,
    showDate: Boolean = false,
) {
    OrbitSectionHeader(title = title, modifier = Modifier.fillMaxWidth(), count = items.size.toString())
    OrbitGroup(items, key = { it.key }, modifier = Modifier.fillMaxWidth()) { occurrence ->
        val item = occurrence.item
        OrbitAgendaRow(
            time = item.dueTime?.toString() ?: stringResource(Res.string.calendar_all_day),
            title = item.title,
            onClick = { onOpen(item.id) },
            modifier = Modifier.fillMaxWidth(),
            label = agendaLabel(item, state.today, showDate),
            faces = item.faces.map { it.face() },
            done = item.done,
            overdue = item.isOverdue(state.today),
            doneDescription = stringResource(Res.string.space_items_done),
        )
    }
}

/** What the time and the header do not say: the date of an overdue item and how far along a list is. */
@Composable
private fun agendaLabel(item: SpaceItem, today: LocalDate?, showDate: Boolean): String? {
    val date = item.dueDate?.takeIf { showDate }?.let { itemDueLabel(it, today) }
    val count = item.checklist?.let { stringResource(Res.string.space_item_entry_count, it.done, it.total) }
    return listOfNotNull(date, count).joinToString(" · ").ifEmpty { null }?.uppercase()
}
