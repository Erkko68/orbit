package com.orbit.app.feature.spacehome

import com.orbit.app.domain.model.Permissions
import com.orbit.app.feature.assistant.assistantUnavailable
import com.orbit.app.feature.item.ItemFace
import kotlinx.datetime.LocalDate
import orbit.shared.generated.resources.Res
import orbit.shared.generated.resources.ic_calendar_selected
import orbit.shared.generated.resources.ic_event
import orbit.shared.generated.resources.ic_task
import orbit.shared.generated.resources.ic_task_selected
import orbit.shared.generated.resources.ic_wallet
import orbit.shared.generated.resources.ic_wallet_selected
import orbit.shared.generated.resources.space_tab_calendar
import orbit.shared.generated.resources.space_tab_expenses
import orbit.shared.generated.resources.space_tab_tasks
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource

/** The header of a space and its selected destination. The items have their own state. */
data class SpaceHomeUiState(
    val name: String = "",
    /** The signed-in user, for the account avatar in the top bar. */
    val userInitials: String = "",
    val userPhotoUrl: String? = null,
    /** The members, whose faces open the settings from the top bar. */
    val faces: List<ItemFace> = emptyList(),
    val tab: SpaceHomeTab = SpaceHomeTab.CALENDAR,
    val today: LocalDate? = null,
    /** What Calendar opens with. Null until the items load, or if they could not. */
    val headline: SpaceHeadline? = null,
    /** The quick add sheet, which also leads to the assistant, is open (#93). */
    val quickAddOpen: Boolean = false,
    /** The sheet of what looks forgotten or repeated is open (#96). */
    val tidyUpOpen: Boolean = false,
    /** The phone has an internet connection, which the assistant needs (#63). */
    val online: Boolean = true,
    /** The assistant is turned on in the user's account (#112). */
    val assistantEnabled: Boolean = true,
    /** The phone can read a receipt, so Expenses offers to start an expense from one. */
    val scanAvailable: Boolean = false,
    /** The day picked in Calendar's month, which its add button creates on (#332). Null when Calendar picks none. */
    val pickedDay: LocalDate? = null,
    /** What the user may do in the space (ADR 0022). Nothing until the space and its members load. */
    val may: Permissions = Permissions().forRole(null),
) {
    /** The shared add button creates an expense on Expenses, an item elsewhere. */
    val canAddItem: Boolean get() = tab != SpaceHomeTab.EXPENSES

    /**
     * The assistant plans for everyone, so it is a way to add only for who may (ADR 0022), and only while it is turned on
     * in their account (#112). Anyone adds by hand.
     */
    val offersAssistant: Boolean get() = canAddItem && may.plan && assistantEnabled

    /** Why the assistant's entry is disabled, or null when it opens. */
    val assistantUnavailable: StringResource? get() = assistantUnavailable(online, assistantEnabled)

    val canAddExpense: Boolean get() = tab == SpaceHomeTab.EXPENSES && may.expenses

    /** Expenses' small button starts an expense from a photo of its receipt. */
    val offersScan: Boolean get() = canAddExpense && scanAvailable

    /** The day a new item starts on: the one picked in Calendar's month. Tasks and the list have none. */
    val newItemDay: LocalDate? get() = pickedDay.takeIf { tab == SpaceHomeTab.CALENDAR }
}

/** What Calendar says first, so a member knows where they stand without reading the agenda. */
sealed interface SpaceHeadline {
    /** The space has no items at all. */
    data object Empty : SpaceHeadline

    /** Nothing is due today for the user. */
    data object AllClear : SpaceHeadline

    data class Due(val count: Int) : SpaceHeadline
}

/** The destinations of a space's bottom bar (ADR 0005). */
enum class SpaceHomeTab(val label: StringResource, val icon: DrawableResource, val selectedIcon: DrawableResource) {
    CALENDAR(Res.string.space_tab_calendar, Res.drawable.ic_event, Res.drawable.ic_calendar_selected),
    TASKS(Res.string.space_tab_tasks, Res.drawable.ic_task, Res.drawable.ic_task_selected),
    EXPENSES(Res.string.space_tab_expenses, Res.drawable.ic_wallet, Res.drawable.ic_wallet_selected),
}
