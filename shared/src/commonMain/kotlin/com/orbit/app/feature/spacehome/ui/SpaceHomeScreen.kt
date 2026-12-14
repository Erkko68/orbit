package com.orbit.app.feature.spacehome.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.orbit.app.core.designsystem.component.OrbitAvatarButton
import com.orbit.app.core.designsystem.component.OrbitFaceStack
import com.orbit.app.core.designsystem.component.OrbitIconButton
import com.orbit.app.core.designsystem.component.OrbitNavigationBar
import com.orbit.app.core.designsystem.component.OrbitNavigationDestination
import com.orbit.app.core.designsystem.component.OrbitTopBar
import com.orbit.app.core.designsystem.theme.OrbitTheme
import com.orbit.app.feature.assistant.ui.AssistantScreen
import com.orbit.app.feature.item.ui.face
import com.orbit.app.feature.spacehome.SpaceHomeTab
import com.orbit.app.feature.spacehome.SpaceHomeViewModel
import com.orbit.app.feature.spacehome.expenses.SpaceExpensesTab
import com.orbit.app.feature.spacehome.items.SpaceItemsTab
import com.orbit.app.feature.tidyup.TidyUpSheet
import kotlinx.datetime.LocalDate
import orbit.shared.generated.resources.Res
import orbit.shared.generated.resources.account_title
import orbit.shared.generated.resources.ic_tune
import orbit.shared.generated.resources.space_back
import orbit.shared.generated.resources.space_settings
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/**
 * A space (ADR 0027): its name in the top bar, which opens the list of spaces through [onBack], and its destinations in
 * the bottom bar. Beside the name the members' faces and a settings button open the space's settings through
 * [onOpenSettings], and the account avatar calls [onOpenAccount]. It opens on Tasks, with the assistant and the expenses
 * on its sides. Each destination loads itself and is a whole screen between the two bars, with its own add button.
 */
@Composable
fun SpaceHomeScreen(
    spaceId: String,
    onBack: () -> Unit,
    onOpenAccount: () -> Unit,
    onOpenItem: (String) -> Unit,
    onNewItem: (LocalDate?) -> Unit,
    onOpenCompleted: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenExpense: (String) -> Unit = {},
    onNewExpense: () -> Unit = {},
    onScanReceipt: () -> Unit = {},
    viewModel: SpaceHomeViewModel = koinViewModel { parametersOf(spaceId) },
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val topBar = @Composable {
        OrbitTopBar(
            title = state.name,
            onTitleClick = onBack,
            onTitleClickLabel = stringResource(Res.string.space_back),
            actions = {
                val settings = stringResource(Res.string.space_settings)
                OrbitFaceStack(state.faces.map { it.face() }, onClick = onOpenSettings, clickLabel = settings)
                OrbitIconButton(Res.drawable.ic_tune, settings, onOpenSettings)
                OrbitAvatarButton(
                    initials = state.userInitials,
                    photoUrl = state.userPhotoUrl,
                    accent = OrbitTheme.accent.fill,
                    contentDescription = stringResource(Res.string.account_title),
                    onClick = onOpenAccount,
                )
            },
        )
    }
    val bottomBar = @Composable {
        OrbitNavigationBar(
            destinations = SpaceHomeTab.entries.map {
                OrbitNavigationDestination(stringResource(it.label), it.icon, it.selectedIcon)
            },
            selectedIndex = state.tab.ordinal,
            onSelect = { viewModel.selectTab(SpaceHomeTab.entries[it]) },
        )
    }
    when (state.tab) {
        SpaceHomeTab.ASSISTANT -> AssistantScreen(
            spaceId = spaceId,
            topBar = topBar,
            onOpenSaved = { viewModel.selectTab(SpaceHomeTab.TASKS) },
            bottomBar = bottomBar,
            unavailable = state.assistantUnavailable?.let { stringResource(it) },
            onTidyUp = viewModel::openTidyUp,
        )

        SpaceHomeTab.TASKS -> SpaceItemsTab(spaceId, topBar, bottomBar, onOpenItem, onNewItem, onOpenCompleted)

        SpaceHomeTab.EXPENSES -> SpaceExpensesTab(
            spaceId, topBar, bottomBar, onOpenExpense,
            onNewExpense = onNewExpense.takeIf { state.may.expenses },
            onScanReceipt = onScanReceipt.takeIf { state.offersScan },
        )
    }
    if (state.tidyUpOpen) TidyUpSheet(spaceId, onDismiss = viewModel::closeTidyUp)
}
