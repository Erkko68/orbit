package com.orbit.app.feature.spacehome.items

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.orbit.app.core.designsystem.component.OrbitActionRow
import com.orbit.app.core.designsystem.component.OrbitEmptyState
import com.orbit.app.domain.model.ContextualTip
import com.orbit.app.feature.contextualtip.ContextualTipCard
import com.orbit.app.core.designsystem.component.OrbitErrorState
import com.orbit.app.core.designsystem.component.OrbitErrorText
import com.orbit.app.core.designsystem.component.OrbitGroup
import com.orbit.app.core.designsystem.component.OrbitLoadingState
import com.orbit.app.core.designsystem.component.OrbitSectionHeader
import com.orbit.app.core.designsystem.component.OrbitTurnCard
import com.orbit.app.core.designsystem.theme.OrbitSpacing
import com.orbit.app.feature.item.ui.itemDueLabel
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.Alignment
import com.orbit.app.core.designsystem.component.OrbitFilterButton
import com.orbit.app.core.designsystem.component.OrbitSegmentedButtons
import com.orbit.app.domain.usecase.ItemMemberFilter
import orbit.shared.generated.resources.filter_all
import orbit.shared.generated.resources.filter_mine
import orbit.shared.generated.resources.items_filters
import orbit.shared.generated.resources.items_filters_active
import com.orbit.app.feature.spacehome.SpaceItemFilterSheet
import orbit.shared.generated.resources.hide
import orbit.shared.generated.resources.item_action_failed
import orbit.shared.generated.resources.load_failed_body
import orbit.shared.generated.resources.Res
import orbit.shared.generated.resources.retry
import orbit.shared.generated.resources.show
import orbit.shared.generated.resources.space_items_done
import orbit.shared.generated.resources.space_items_nothing_to_do
import orbit.shared.generated.resources.space_items_all_completed
import orbit.shared.generated.resources.space_items_empty_body
import orbit.shared.generated.resources.space_items_empty_title
import orbit.shared.generated.resources.ic_add
import orbit.shared.generated.resources.items_filtered_empty
import orbit.shared.generated.resources.space_add_task_row
import orbit.shared.generated.resources.space_items_load_failed
import orbit.shared.generated.resources.space_items_loading
import orbit.shared.generated.resources.turn_action_done
import orbit.shared.generated.resources.turn_label
import orbit.shared.generated.resources.turn_label_due
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/**
 * The Tasks destination, one list: a switch between the user's things and everyone's beside the button that opens the
 * other filters, what is the user's turn, then what is to do grouped by when it is due and, folded to its count at the
 * bottom, Done. Tasks and lists are the same row, and its check is the one place an item is ticked from a list.
 */
@Composable
internal fun SpaceItemsTab(
    spaceId: String,
    onOpenItem: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SpaceItemsViewModel = koinViewModel(key = "items-$spaceId") { parametersOf(spaceId) },
    onNewItem: (() -> Unit)? = null,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    Column(modifier, verticalArrangement = Arrangement.spacedBy(OrbitSpacing.sm)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(OrbitSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OrbitSegmentedButtons(
                options = listOf(stringResource(Res.string.filter_mine), stringResource(Res.string.filter_all)),
                selectedIndex = when (state.filters.selection.member) {
                    ItemMemberFilter.Mine -> 0
                    ItemMemberFilter.All -> 1
                    is ItemMemberFilter.Member -> null
                },
                onSelect = { viewModel.selectMemberFilter(if (it == 0) ItemMemberFilter.Mine else ItemMemberFilter.All) },
                modifier = Modifier.weight(1f),
            )
            OrbitFilterButton(
                activeCount = state.filters.sheetCount,
                contentDescription = if (state.filters.sheetCount == 0) stringResource(Res.string.items_filters)
                else stringResource(Res.string.items_filters_active, state.filters.sheetCount),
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

            state.isEmpty -> {
                OrbitEmptyState(
                    title = stringResource(Res.string.space_items_empty_title),
                    body = stringResource(
                        if (state.filters.activeCount == 0) Res.string.space_items_empty_body
                        else Res.string.items_filtered_empty,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (state.filters.activeCount == 0 && onNewItem != null) {
                    OrbitActionRow(
                        stringResource(Res.string.space_add_task_row), Res.drawable.ic_add, onNewItem,
                        Modifier.fillMaxWidth(), wrapText = true,
                    )
                }
            }
        }
        if (state.failed) {
            OrbitErrorText(stringResource(Res.string.item_action_failed))
        }
        state.turn?.let { turn ->
            TurnCard(turn, state, viewModel::finishTurn, onOpen = { onOpenItem(turn.id) })
            if (turn.rotating && !turn.done && !state.loading && !state.loadFailed) {
                ContextualTipCard(ContextualTip.ROTATION)
            }
        }
        for (group in state.todoGroups) {
            OrbitSectionHeader(
                title = stringResource(group.due.label),
                modifier = Modifier.fillMaxWidth(),
                count = group.items.size.toString(),
            )
            Rows(group.items, state, viewModel, onOpenItem)
        }
        if (state.showNothingToDo) {
            OrbitEmptyState(
                title = stringResource(Res.string.space_items_nothing_to_do),
                body = stringResource(Res.string.space_items_all_completed),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (state.done.isNotEmpty()) {
            OrbitSectionHeader(
                title = stringResource(Res.string.space_items_done),
                modifier = Modifier.fillMaxWidth(),
                count = state.done.size.toString(),
                action = stringResource(if (state.showingDone) Res.string.hide else Res.string.show),
                onAction = viewModel::toggleDoneSection,
            )
            if (state.showingDone) Rows(state.done, state, viewModel, onOpenItem)
        }
    }
    SpaceItemFilterSheet(state.filters, viewModel::selectMemberFilter, viewModel::selectKind, viewModel::dismissFilters)
}

@Composable
private fun Rows(
    items: List<SpaceItem>,
    state: SpaceItemsUiState,
    viewModel: SpaceItemsViewModel,
    onOpen: (String) -> Unit
) {
    OrbitGroup(items, key = { it.rowKey }, modifier = Modifier.fillMaxWidth()) { item ->
        SpaceItemRow(
            item = item,
            today = state.today,
            onClick = { onOpen(item.id) },
            onDoneChange = { done -> if (item.completionId == null) viewModel.toggleDone(item.id, done) },
            submitting = state.submitting || item.completionId != null || !item.canDo,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun TurnCard(turn: SpaceItem, state: SpaceItemsUiState, onAction: () -> Unit, onOpen: () -> Unit) {
    val due = turn.dueDate?.let { itemDueLabel(it, state.today) }
    OrbitTurnCard(
        label = due?.let { stringResource(Res.string.turn_label_due, it) } ?: stringResource(Res.string.turn_label),
        title = turn.title,
        actionText = stringResource(Res.string.turn_action_done),
        onAction = onAction,
        onOpen = onOpen,
        initials = state.userInitials.ifEmpty { null },
        photoUrl = state.userPhotoUrl,
        enabled = !state.submitting,
        modifier = Modifier.fillMaxWidth(),
    )
}
