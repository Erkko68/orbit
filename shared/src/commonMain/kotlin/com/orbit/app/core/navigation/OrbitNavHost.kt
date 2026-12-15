package com.orbit.app.core.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptionsBuilder
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.orbit.app.core.designsystem.theme.OrbitMotion
import com.orbit.app.core.PendingInvitation
import com.orbit.app.core.designsystem.component.OrbitIconButton
import com.orbit.app.core.designsystem.component.OrbitStartup
import com.orbit.app.core.designsystem.component.OrbitTopBar
import com.orbit.app.feature.account.ui.AccountScreen
import com.orbit.app.feature.activity.ui.ActivityScreen
import com.orbit.app.feature.assistant.ui.AssistantScreen
import com.orbit.app.feature.auth.SessionStart
import com.orbit.app.feature.auth.SessionViewModel
import com.orbit.app.feature.auth.ui.CreateAccountScreen
import com.orbit.app.feature.auth.ui.SignInScreen
import com.orbit.app.feature.completed.ui.CompletedScreen
import com.orbit.app.feature.expense.ui.ExpenseScreen
import com.orbit.app.feature.item.ui.ItemScreen
import com.orbit.app.feature.member.ui.MemberScreen
import com.orbit.app.feature.newspace.ui.NewSpaceScreen
import com.orbit.app.feature.planreview.ui.PlanReviewScreen
import com.orbit.app.feature.space.ui.SpaceScreen
import com.orbit.app.feature.spacehome.ui.SpaceHomeScreen
import com.orbit.app.feature.spacesettings.ui.SpaceSettingsScreen
import com.orbit.app.feature.spacetemplate.ui.SpaceTemplateScreen
import orbit.shared.generated.resources.Res
import orbit.shared.generated.resources.close
import orbit.shared.generated.resources.ic_close
import orbit.shared.generated.resources.interview_title
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

/**
 * The auth gate and the app's routes: signed out, only sign-in; signed in, the spaces, their homes, settings,
 * members and items, each a screen on the stack. Each side gets its own back stack, so signing in or out never leaves a way back across.
 * A signed-in user starts in the space they opened last, or in the list if there is none. An invitation
 * link brings them to the list, which opens the new space screen, ready to join.
 */
@Composable
fun OrbitNavHost(
    sessionViewModel: SessionViewModel = koinViewModel(),
    pendingInvitation: PendingInvitation = koinInject(),
) {
    LifecycleResumeEffect(sessionViewModel) {
        sessionViewModel.onResume()
        onPauseOrDispose { }
    }
    val start = sessionViewModel.start.collectAsStateWithLifecycle().value
    if (start == null) {
        OrbitStartup()
        return
    }
    key(start) {
        val navController = rememberNavController()
        val invitation by pendingInvitation.code.collectAsStateWithLifecycle()
        LaunchedEffect(invitation, start) {
            if (invitation != null && start != SessionStart.SignedOut) navController.showSpaces()
        }
        val startDestination = when (start) {
            SessionStart.SignedOut -> SignInRoute
            SessionStart.Spaces -> SpacesRoute
            is SessionStart.Space -> SpaceHomeRoute(start.spaceId)
        }
        NavHost(
            navController = navController,
            startDestination = startDestination,
            enterTransition = { OrbitMotion.push() },
            exitTransition = { OrbitMotion.pushAway() },
            popEnterTransition = { OrbitMotion.popBack() },
            popExitTransition = { OrbitMotion.pop() },
        ) {
            screen<SignInRoute>(navController) { _, nav ->
                SignInScreen(onCreateAccount = { nav.go(CreateAccountRoute) })
            }
            screen<CreateAccountRoute>(navController) { _, nav -> CreateAccountScreen(onSignIn = { nav.back() }) }
            screen<SpacesRoute>(navController) { _, nav ->
                SpaceScreen(
                    onOpenSpace = { spaceId -> nav.go(SpaceHomeRoute(spaceId)) },
                    onOpenAccount = { nav.go(AccountRoute) },
                    onNewSpace = { nav.go(NewSpaceRoute) { launchSingleTop = true } },
                    onOpenAssistant = { nav.go(NewSpacePlanRoute) { launchSingleTop = true } },
                    onOpenTemplates = { nav.go(TemplatesRoute) { launchSingleTop = true } },
                )
            }
            screen<TemplatesRoute>(navController) { _, nav ->
                SpaceTemplateScreen(
                    onBack = { nav.back() },
                    // The board takes the template's place, as it does the assistant's chat.
                    onPlanReady = {
                        nav.go(PlanReviewRoute) { popUpTo<TemplatesRoute> { inclusive = true } }
                    },
                )
            }
            screen<NewSpaceRoute>(navController) { _, nav ->
                NewSpaceScreen(
                    onClose = { nav.back() },
                    onOpenAssistant = { nav.go(NewSpacePlanRoute) { launchSingleTop = true } },
                    onOpenSpace = { spaceId ->
                        nav.go(SpaceHomeRoute(spaceId)) {
                            popUpTo<NewSpaceRoute> { inclusive = true }
                        }
                    },
                )
            }
            screen<AccountRoute>(navController) { _, nav ->
                AccountScreen(onBack = { nav.back() })
            }
            screen<SpaceHomeRoute>(navController) { entry, nav ->
                val spaceId = entry.toRoute<SpaceHomeRoute>().spaceId
                SpaceHomeScreen(
                    spaceId = spaceId,
                    onBack = { nav.showSpaces() },
                    onOpenAccount = { nav.go(AccountRoute) },
                    onOpenItem = { itemId -> nav.go(ItemRoute(spaceId = spaceId, itemId = itemId)) },
                    onNewItem = { day -> nav.go(ItemRoute(spaceId = spaceId, date = day?.toString().orEmpty())) },
                    onOpenCompleted = { nav.go(CompletedRoute(spaceId)) },
                    onOpenSettings = { nav.go(SpaceSettingsRoute(spaceId)) },
                    onOpenExpense = { id -> nav.go(ExpenseRoute(spaceId, id)) },
                    onNewExpense = { nav.go(ExpenseRoute(spaceId)) },
                    onScanReceipt = { nav.go(ExpenseRoute(spaceId, scan = true)) },
                )
            }
            screen<CompletedRoute>(navController) { entry, nav ->
                val spaceId = entry.toRoute<CompletedRoute>().spaceId
                CompletedScreen(
                    spaceId = spaceId,
                    onBack = { nav.back() },
                    onOpenItem = { itemId -> nav.go(ItemRoute(spaceId, itemId)) },
                )
            }
            screen<SpaceSettingsRoute>(navController) { entry, nav ->
                val spaceId = entry.toRoute<SpaceSettingsRoute>().spaceId
                SpaceSettingsScreen(
                    spaceId = spaceId,
                    onBack = { nav.back() },
                    onOpenMember = { userId -> nav.go(MemberRoute(spaceId, userId)) },
                    onOpenActivity = { nav.go(ActivityRoute(spaceId)) },
                    onGone = { nav.showSpaces() },
                )
            }
            screen<ActivityRoute>(navController) { entry, nav ->
                ActivityScreen(
                    spaceId = entry.toRoute<ActivityRoute>().spaceId,
                    onBack = { nav.back() },
                )
            }
            screen<MemberRoute>(navController) { entry, nav ->
                val route = entry.toRoute<MemberRoute>()
                MemberScreen(
                    spaceId = route.spaceId,
                    userId = route.userId,
                    onBack = { nav.back() },
                    onOpenItem = { itemId -> nav.go(ItemRoute(route.spaceId, itemId)) },
                )
            }
            screen<ItemRoute>(navController) { entry, nav ->
                val route = entry.toRoute<ItemRoute>()
                // A new item's cost comes back here from the expense screen (#300).
                val plannedCost by entry.savedStateHandle.getStateFlow(PLANNED_COST, "").collectAsStateWithLifecycle()
                ItemScreen(
                    spaceId = route.spaceId,
                    itemId = route.itemId,
                    onBack = { nav.back() },
                    proposalId = route.proposalId,
                    date = route.date,
                    onOpenCost = { draft ->
                        nav.go(ExpenseRoute(route.spaceId, itemId = route.itemId, draftCost = draft))
                    },
                    plannedCost = plannedCost,
                    onPlannedCostTaken = { entry.savedStateHandle[PLANNED_COST] = "" },
                )
            }
            screen<ExpenseRoute>(navController) { entry, nav ->
                val route = entry.toRoute<ExpenseRoute>()
                ExpenseScreen(
                    spaceId = route.spaceId,
                    expenseId = route.expenseId,
                    onBack = { nav.back() },
                    itemId = route.itemId,
                    draftCost = route.draftCost,
                    scan = route.scan,
                    onOpenItem = { itemId -> nav.go(ItemRoute(route.spaceId, itemId)) },
                    onCostPlanned = { navController.previousBackStackEntry?.savedStateHandle?.set(PLANNED_COST, it) },
                )
            }
            screen<NewSpacePlanRoute>(navController) { _, nav ->
                // Closing goes back to where it was opened from, which has the manual way.
                AssistantScreen(
                    spaceId = "",
                    topBar = {
                        OrbitTopBar(
                            title = stringResource(Res.string.interview_title),
                            navigationIcon = {
                                OrbitIconButton(Res.drawable.ic_close, stringResource(Res.string.close), { nav.back() })
                            },
                        )
                    },
                    onOpenSaved = nav::openNewSpace,
                )
            }
            screen<PlanReviewRoute>(navController) { _, nav ->
                PlanReviewScreen(
                    spaceId = "",
                    onBack = { nav.back() },
                    onOpenProposal = { id -> nav.go(ItemRoute("", proposalId = id)) },
                    onSaved = nav::openNewSpace,
                )
            }
        }
    }
}

/** Shows the list of spaces: the one under the current screen, or a new one if the app opened straight into a space. */
private fun NavController.showSpaces() {
    if (!popBackStack<SpacesRoute>(inclusive = false)) {
        navigate(SpacesRoute) {
            launchSingleTop = true
            popUpTo<SpaceHomeRoute> { inclusive = true }
        }
    }
}

/** Opens a space a plan just made over the list, as one created by hand. */
private fun NavController.openNewSpace(spaceId: String) {
    navigate(SpaceHomeRoute(spaceId)) { popUpTo<SpacesRoute> { inclusive = false } }
}

/**
 * A route whose screen moves through [Navigator]: what it does is dropped once its entry is no longer on top, so a
 * double tap, or a tap on a screen sliding away, never pushes a second screen or pops one too many. Unlike
 * `dropUnlessResumed`, the screen on top acts while it still slides in: a back tap there is never lost.
 */
private inline fun <reified T : Any> NavGraphBuilder.screen(
    navController: NavController,
    noinline content: @Composable (NavBackStackEntry, Navigator) -> Unit,
) = composable<T> { entry -> content(entry, remember(entry) { Navigator(navController, entry) }) }

/** Navigation from [entry]'s screen, while it is the one on top. */
private class Navigator(private val controller: NavController, private val entry: NavBackStackEntry) {
    private val onTop: Boolean get() = controller.currentBackStackEntry?.id == entry.id

    fun <T : Any> go(route: T, options: NavOptionsBuilder.() -> Unit = {}) {
        if (onTop) controller.navigate(route, options)
    }

    fun back() {
        if (onTop) controller.popBackStack()
    }

    /** Not only from a tap: a space that is gone sends any of its screens to the list. Going there twice is once. */
    fun showSpaces() = controller.showSpaces()

    fun openNewSpace(spaceId: String) {
        if (onTop) controller.openNewSpace(spaceId)
    }
}
