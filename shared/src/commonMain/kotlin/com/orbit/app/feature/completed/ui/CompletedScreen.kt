package com.orbit.app.feature.completed.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.orbit.app.core.designsystem.component.OrbitDayLabel
import com.orbit.app.core.designsystem.component.OrbitEmptyState
import com.orbit.app.core.designsystem.component.OrbitErrorState
import com.orbit.app.core.designsystem.component.OrbitErrorText
import com.orbit.app.core.designsystem.component.OrbitIconButton
import com.orbit.app.core.designsystem.component.OrbitLoadingState
import com.orbit.app.core.designsystem.component.OrbitScreen
import com.orbit.app.core.designsystem.component.OrbitTopBar
import com.orbit.app.core.designsystem.component.orbitGroup
import com.orbit.app.feature.completed.CompletedViewModel
import com.orbit.app.feature.item.ui.itemDueLabel
import com.orbit.app.feature.spacehome.items.SpaceItemRow
import orbit.shared.generated.resources.Res
import orbit.shared.generated.resources.back
import orbit.shared.generated.resources.completed_empty_body
import orbit.shared.generated.resources.completed_empty_title
import orbit.shared.generated.resources.completed_title
import orbit.shared.generated.resources.ic_arrow_back
import orbit.shared.generated.resources.item_action_failed
import orbit.shared.generated.resources.item_reopen
import orbit.shared.generated.resources.load_failed_body
import orbit.shared.generated.resources.retry
import orbit.shared.generated.resources.space_items_load_failed
import orbit.shared.generated.resources.space_items_loading
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/**
 * What was completed in a space, a route from Tasks: one group of rows per day, newest first. A row opens in
 * place, and there it can be reopened, except an earlier occurrence of a recurring item, which is open again already.
 */
@Composable
fun CompletedScreen(
    spaceId: String,
    onBack: () -> Unit,
    onOpenItem: (String) -> Unit,
    viewModel: CompletedViewModel = koinViewModel { parametersOf(spaceId) },
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    OrbitScreen(
        topBar = {
            OrbitTopBar(
                title = stringResource(Res.string.completed_title),
                navigationIcon = { OrbitIconButton(Res.drawable.ic_arrow_back, stringResource(Res.string.back), onBack) },
            )
        },
        list = {
            if (state.failed) item(key = "failed") {
                OrbitErrorText(stringResource(Res.string.item_action_failed), Modifier.fillMaxWidth())
            }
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

                state.items.isEmpty() -> item {
                    OrbitEmptyState(
                        title = stringResource(Res.string.completed_empty_title),
                        body = stringResource(Res.string.completed_empty_body),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                else -> state.days.forEach { day ->
                    item(key = day.date.toString()) {
                        OrbitDayLabel(
                            itemDueLabel(day.date, state.today), Modifier.fillMaxWidth(), strong = day.date == state.today,
                        )
                    }
                    orbitGroup(day.items, key = { it.rowKey }) { item ->
                        SpaceItemRow(
                            item = item,
                            label = listOfNotNull(item.doneBy, item.doneTime?.toString()).joinToString(" · "),
                            expanded = state.openRow == item.rowKey,
                            onToggle = { viewModel.toggleRow(item.rowKey) },
                            onOpen = { onOpenItem(item.id) },
                            action = stringResource(Res.string.item_reopen).takeIf { item.canDo && item.completionId == null },
                            onAction = { viewModel.reopen(item.id) },
                            actionEnabled = !state.submitting,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        },
    )
}
