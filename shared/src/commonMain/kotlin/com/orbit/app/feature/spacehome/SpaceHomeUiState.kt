package com.orbit.app.feature.spacehome

import com.orbit.app.domain.model.Permissions
import com.orbit.app.feature.assistant.assistantUnavailable
import com.orbit.app.feature.item.ItemFace
import orbit.shared.generated.resources.Res
import orbit.shared.generated.resources.assistant_not_allowed
import orbit.shared.generated.resources.ic_sparkle
import orbit.shared.generated.resources.ic_sparkle_selected
import orbit.shared.generated.resources.ic_task
import orbit.shared.generated.resources.ic_task_selected
import orbit.shared.generated.resources.ic_wallet
import orbit.shared.generated.resources.ic_wallet_selected
import orbit.shared.generated.resources.space_tab_assistant
import orbit.shared.generated.resources.space_tab_expenses
import orbit.shared.generated.resources.space_tab_tasks
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource

/** The header of a space and its selected destination, which has its own state. */
data class SpaceHomeUiState(
    val name: String = "",
    /** The signed-in user, for the account avatar in the top bar. */
    val userInitials: String = "",
    val userPhotoUrl: String? = null,
    /** The members, whose faces open the settings from the top bar. */
    val faces: List<ItemFace> = emptyList(),
    val tab: SpaceHomeTab = SpaceHomeTab.TASKS,
    /** The sheet of what looks forgotten or repeated is open (#96). */
    val tidyUpOpen: Boolean = false,
    /** The phone has an internet connection, which the assistant needs (#63). */
    val online: Boolean = true,
    /** The assistant is turned on in the user's account (#112). */
    val assistantEnabled: Boolean = true,
    /** The phone can read a receipt, so Expenses offers to start an expense from one. */
    val scanAvailable: Boolean = false,
    /** What the user may do in the space (ADR 0022). Nothing until the space and its members load. */
    val may: Permissions = Permissions().forRole(null),
) {
    /** Why the assistant cannot be used, or null when it can: it plans for everyone, so only for who may (ADR 0022). */
    val assistantUnavailable: StringResource?
        get() = if (may.plan) assistantUnavailable(online, assistantEnabled) else Res.string.assistant_not_allowed

    /** Expenses' small button starts an expense from a photo of its receipt. */
    val offersScan: Boolean get() = may.expenses && scanAvailable
}

/** The destinations of a space's bottom bar, with what is used every day in the middle (ADR 0027). */
enum class SpaceHomeTab(val label: StringResource, val icon: DrawableResource, val selectedIcon: DrawableResource) {
    ASSISTANT(Res.string.space_tab_assistant, Res.drawable.ic_sparkle, Res.drawable.ic_sparkle_selected),
    TASKS(Res.string.space_tab_tasks, Res.drawable.ic_task, Res.drawable.ic_task_selected),
    EXPENSES(Res.string.space_tab_expenses, Res.drawable.ic_wallet, Res.drawable.ic_wallet_selected),
}
