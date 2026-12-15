package com.orbit.app.feature.spacehome.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.orbit.app.core.designsystem.component.OrbitAvatarButton
import com.orbit.app.core.designsystem.component.OrbitEmptyState
import com.orbit.app.core.designsystem.component.OrbitFaceStack
import com.orbit.app.core.designsystem.component.OrbitIconButton
import com.orbit.app.core.designsystem.component.OrbitNavigationBar
import com.orbit.app.core.designsystem.component.OrbitNavigationDestination
import com.orbit.app.core.designsystem.component.OrbitScreen
import com.orbit.app.core.designsystem.component.OrbitTopBar
import com.orbit.app.core.designsystem.theme.OrbitMotion
import com.orbit.app.core.designsystem.theme.OrbitTheme
import com.orbit.app.feature.assistant.ui.AssistantScreen
import com.orbit.app.feature.item.ui.face
import com.orbit.app.feature.spacehome.SpaceHomeTab
import com.orbit.app.feature.spacehome.SpaceHomeViewModel
import com.orbit.app.feature.spacehome.expenses.SpaceExpensesTab
import com.orbit.app.feature.spacehome.items.SpaceItemsTab
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import orbit.shared.generated.resources.Res
import orbit.shared.generated.resources.account_title
import orbit.shared.generated.resources.ic_settings
import orbit.shared.generated.resources.space_back
import orbit.shared.generated.resources.space_read_only
import orbit.shared.generated.resources.space_read_only_body
import orbit.shared.generated.resources.space_settings
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/**
 * A space (ADR 0027): its name in the top bar, which opens the list of spaces through [onBack], and its destinations in
 * the bottom bar. Beside the name the members' faces and a settings button open the space's settings through
 * [onOpenSettings], and the account avatar calls [onOpenAccount]. It opens on Tasks, with the assistant and the expenses
 * on its sides. Each destination loads itself and is a whole screen between the two bars, with its own add button. A
 * swipe sideways moves to the next destination, as the bar does.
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
                OrbitFaceStack(
                    state.faces.map { it.face() },
                    Modifier.weight(1f, fill = false),
                    onClick = onOpenSettings,
                    clickLabel = settings,
                )
                OrbitIconButton(Res.drawable.ic_settings, settings, onOpenSettings)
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
    // The pager is a Compose holder, like a scroll state: the destination itself lives in the UiState, and the pager
    // follows it. Only a swipe goes the other way: a slide the bar started reports nothing, or one cut short by the
    // next tap would report the page it stopped on and take that tap back.
    val pager = rememberPagerState(initialPage = state.tab.ordinal) { SpaceHomeTab.entries.size }
    val swipe = remember(pager) { Swipe() }
    val focus = LocalFocusManager.current
    LaunchedEffect(state.tab) {
        swipe.happened = false
        // The composer left behind lets go of the keyboard, and of its page.
        focus.clearFocus()
        if (pager.targetPage != state.tab.ordinal) {
            pager.animateScrollToPage(state.tab.ordinal, animationSpec = OrbitMotion.spatial())
        }
    }
    LaunchedEffect(pager) {
        launch {
            pager.interactionSource.interactions.collect { if (it is DragInteraction.Start) swipe.happened = true }
        }
        snapshotFlow { pager.settledPage }.collect {
            if (swipe.happened) {
                swipe.happened = false
                viewModel.selectTab(SpaceHomeTab.entries[it])
            }
        }
    }
    // The keyboard is only up for the assistant's composer, which then sits on it without the bar.
    val typing = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val page by animateColorAsState(OrbitTheme.accent.page, OrbitMotion.effects())
    // The bars stay put while the destinations between them slide, by a swipe or a tap on the bar.
    Column(Modifier.fillMaxSize().background(page)) {
        topBar()
        HorizontalPager(
            pager,
            Modifier
                .weight(1f)
                .consumeWindowInsets(WindowInsets.statusBars)
                .then(if (typing) Modifier else Modifier.consumeWindowInsets(WindowInsets.navigationBars)),
            key = { SpaceHomeTab.entries[it] },
        ) { index ->
            when (SpaceHomeTab.entries[index]) {
                SpaceHomeTab.ASSISTANT -> if (state.archived) {
                    OrbitScreen {
                        OrbitEmptyState(
                            title = stringResource(Res.string.space_read_only),
                            body = stringResource(Res.string.space_read_only_body),
                        )
                    }
                } else AssistantScreen(
                    spaceId = spaceId,
                    topBar = {},
                    onOpenSaved = { viewModel.selectTab(SpaceHomeTab.TASKS) },
                    unavailable = state.assistantUnavailable?.let { stringResource(it) },
                )

                SpaceHomeTab.TASKS -> SpaceItemsTab(spaceId, onOpenItem, onNewItem, onOpenCompleted)

                SpaceHomeTab.EXPENSES -> SpaceExpensesTab(
                    spaceId, onOpenExpense,
                    onNewExpense = onNewExpense.takeIf { state.offersNewExpense },
                    onScanReceipt = onScanReceipt.takeIf { state.offersScan },
                )
            }
        }
        if (!typing) bottomBar()
    }
}

/** Whether the user dragged the pager since the bar last moved it: gesture bookkeeping, like a scroll state. */
private class Swipe {
    var happened = false
}
