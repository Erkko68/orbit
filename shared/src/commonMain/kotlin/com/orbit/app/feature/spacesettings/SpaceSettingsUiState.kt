package com.orbit.app.feature.spacesettings

import com.orbit.app.core.currencyChoices
import com.orbit.app.domain.model.DEFAULT_CURRENCY
import com.orbit.app.domain.model.Permissions
import com.orbit.app.domain.model.Role
import com.orbit.app.domain.model.currenciesLike
import orbit.shared.generated.resources.Res
import orbit.shared.generated.resources.permissions_expenses
import orbit.shared.generated.resources.permissions_expenses_body
import orbit.shared.generated.resources.permissions_invite
import orbit.shared.generated.resources.permissions_invite_body
import orbit.shared.generated.resources.permissions_plan
import orbit.shared.generated.resources.permissions_plan_body
import org.jetbrains.compose.resources.StringResource

/**
 * The settings screen of a space: an owner or admin renames it in a sheet and invites people, anyone sees its members,
 * the owner deletes it and everyone else leaves it.
 */
data class SpaceSettingsUiState(
    /** The user's role in the space. Null until the members load, and for someone outside it. */
    val role: Role? = null,
    /** The space's name as saved. */
    val spaceName: String = "",
    /** The space's currency as saved. */
    val currency: String = DEFAULT_CURRENCY,
    /** The currency sheet is open, and what is typed in its search. */
    val pickingCurrency: Boolean = false,
    val currencyQuery: String = "",
    val savingCurrency: Boolean = false,
    /** The last currency change failed. Cleared by the next attempt or by closing the sheet. */
    val currencyFailed: Boolean = false,
    /** What the space lets its members do, as saved (ADR 0022). */
    val permissions: Permissions = Permissions(),
    val savingPermissions: Boolean = false,
    /** The last change to them failed. Cleared by the next one. */
    val permissionsFailed: Boolean = false,
    /** The rename sheet is open. */
    val renaming: Boolean = false,
    /** The name being typed in it, until it is saved. */
    val nameDraft: String? = null,
    val saving: Boolean = false,
    /** The last save failed. Cleared by the next edit or attempt. */
    val failed: Boolean = false,
    /** The sheet of what looks forgotten or repeated is open (#96). */
    val tidyUpOpen: Boolean = false,
    /** The dialog asks to confirm leaving the space, or deleting it for the owner. */
    val confirmingExit: Boolean = false,
    /** Leaving or deleting is under way. */
    val exiting: Boolean = false,
    /** The last attempt to leave or delete failed. Cleared by the next attempt or by closing the dialog. */
    val exitFailed: Boolean = false,
    /** The user left or deleted the space, so the app goes back to the list of spaces. */
    val gone: Boolean = false,
    /** Null when the confirmation is closed, otherwise the status the owner is confirming. */
    val archiveTarget: Boolean? = null,
    val archived: Boolean? = null,
    val savingArchive: Boolean = false,
    val archiveFailed: Boolean = false,
) {
    val canChangeArchive: Boolean get() = role == Role.OWNER && archived != null

    /** An owner or admin edits the name, the currency and what members may do. */
    val canEdit: Boolean get() = !readOnly && role?.managesSpace == true
    val readOnly: Boolean get() = archived == true

    /** Everyone sees what members may do; an owner or admin changes it, one switch at a time. */
    val canChangePermissions: Boolean get() = canEdit && !savingPermissions

    /** Nothing is converted, so only the currencies whose amounts mean the same. */
    val currencyChoices: List<Pair<String, String>> get() = currencyChoices(currenciesLike(currency), currencyQuery)

    /** The owner's way out is deleting the space for everyone; everyone else leaves it. */
    val deletes: Boolean get() = role == Role.OWNER

    val name: String get() = nameDraft ?: spaceName

    /** Something differs from what is saved, so Save can go. */
    val changed: Boolean
        get() = nameDraft != null && nameDraft.trim() != spaceName

    val canSave: Boolean get() = canEdit && changed && name.isNotBlank() && !saving
}

/** The switches of "Members can" (ADR 0022), in their order on the screen. */
enum class MemberPermission(val title: StringResource, val body: StringResource) {
    PLAN(Res.string.permissions_plan, Res.string.permissions_plan_body),
    EXPENSES(Res.string.permissions_expenses, Res.string.permissions_expenses_body),
    INVITE(Res.string.permissions_invite, Res.string.permissions_invite_body),
    ;

    fun isOn(permissions: Permissions): Boolean = when (this) {
        PLAN -> permissions.plan
        EXPENSES -> permissions.expenses
        INVITE -> permissions.invite
    }

    fun toggled(permissions: Permissions): Permissions = when (this) {
        PLAN -> permissions.copy(plan = !permissions.plan)
        EXPENSES -> permissions.copy(expenses = !permissions.expenses)
        INVITE -> permissions.copy(invite = !permissions.invite)
    }
}
