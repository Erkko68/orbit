package com.orbit.app.feature.spacesettings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.orbit.app.core.attempt
import com.orbit.app.core.orOnFailure
import com.orbit.app.domain.model.DEFAULT_CURRENCY
import com.orbit.app.domain.model.Permissions
import com.orbit.app.domain.model.roleOf
import com.orbit.app.domain.repository.AuthRepository
import com.orbit.app.domain.repository.SpaceRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The settings of a space: an owner or admin renames it, the owner deletes it, anyone else leaves. */
class SpaceSettingsViewModel(
    private val spaceId: String,
    private val spaces: SpaceRepository,
    auth: AuthRepository,
) : ViewModel() {
    /** What the user is doing on the screen. The rest stays empty: [uiState] fills it from the repositories. */
    private val form = MutableStateFlow(SpaceSettingsUiState())

    /** Members who cannot be read cannot be checked, so nothing can be edited until they load. */
    val uiState: StateFlow<SpaceSettingsUiState> = combine(
        spaces.observeSpaces().orOnFailure("Loading the spaces", emptyList()),
        spaces.observeMembers(spaceId).orOnFailure("Loading the members of $spaceId", emptyList()),
        auth.session,
        form,
    ) { all, members, user, form ->
        val space = all.firstOrNull { it.id == spaceId }
        form.copy(
            role = members.roleOf(user?.id),
            spaceName = space?.name.orEmpty(),
            currency = space?.currency ?: DEFAULT_CURRENCY,
            permissions = space?.permissions ?: Permissions(),
            archived = space?.archived,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SpaceSettingsUiState())

    /** Opens the rename sheet on the name as saved, for an owner or admin. */
    fun openRename() {
        val state = uiState.value
        if (state.canEdit) form.update { it.copy(renaming = true, nameDraft = state.spaceName, failed = false) }
    }

    /** Closes the rename sheet and forgets what was typed, unless the save is still running. */
    fun dismissRename() = form.update { if (it.saving) it else it.copy(renaming = false, nameDraft = null, failed = false) }

    fun onNameChange(name: String) = form.update { it.copy(nameDraft = name, failed = false) }

    /** Saves the new name and closes the sheet. A failure keeps what was typed and says so. */
    fun save() {
        val state = uiState.value
        if (!state.canSave) return
        val name = state.name.trim()
        form.update { it.copy(saving = true, failed = false) }
        viewModelScope.launch {
            attempt("Saving the settings of space $spaceId") { spaces.renameSpace(spaceId, name) }
                .onSuccess { form.update { it.copy(renaming = false, nameDraft = null, saving = false) } }
                .onFailure { form.update { it.copy(saving = false, failed = true) } }
        }
    }

    /** Opens the currency sheet, for an owner or admin. */
    fun openCurrency() {
        if (uiState.value.canEdit) form.update { it.copy(pickingCurrency = true, currencyQuery = "", currencyFailed = false) }
    }

    fun dismissCurrency() = form.update { if (it.savingCurrency) it else it.copy(pickingCurrency = false, currencyFailed = false) }

    fun onCurrencyQueryChange(query: String) = form.update { it.copy(currencyQuery = query) }

    /** Saves the picked currency and closes the sheet. A failure keeps it open and says so. */
    fun changeCurrency(currency: String) {
        val state = uiState.value
        if (!state.canEdit || state.savingCurrency) return
        if (currency == state.currency) return dismissCurrency()
        form.update { it.copy(savingCurrency = true, currencyFailed = false) }
        viewModelScope.launch {
            attempt("Changing the currency of space $spaceId") { spaces.changeCurrency(spaceId, currency) }
                .onSuccess { form.update { it.copy(savingCurrency = false, pickingCurrency = false) } }
                .onFailure { form.update { it.copy(savingCurrency = false, currencyFailed = true) } }
        }
    }

    /** Turns one of the switches of "Members can" on or off, for an owner or admin. A failure leaves it as saved and says so. */
    fun togglePermission(permission: MemberPermission) {
        val state = uiState.value
        if (!state.canChangePermissions) return
        val next = permission.toggled(state.permissions)
        form.update { it.copy(savingPermissions = true, permissionsFailed = false) }
        viewModelScope.launch {
            val result = attempt("Changing what members may do in space $spaceId") { spaces.setPermissions(spaceId, next) }
            form.update { it.copy(savingPermissions = false, permissionsFailed = result.isFailure) }
        }
    }

    fun openTidyUp() {
        if (!uiState.value.readOnly) form.update { it.copy(tidyUpOpen = true) }
    }

    fun closeTidyUp() = form.update { it.copy(tidyUpOpen = false) }

    fun openArchiveConfirmation() {
        val state = uiState.value
        val archived = state.archived ?: return
        if (state.canChangeArchive) {
            form.update { it.copy(archiveTarget = !archived, archiveFailed = false) }
        }
    }

    fun dismissArchiveConfirmation() = form.update {
        if (it.savingArchive) it else it.copy(archiveTarget = null, archiveFailed = false)
    }

    fun confirmArchiveChange() {
        val target = form.value.archiveTarget ?: return
        if (!uiState.value.canChangeArchive || form.value.savingArchive) return
        form.update { it.copy(savingArchive = true, archiveFailed = false) }
        viewModelScope.launch {
            attempt("Changing archive status of space $spaceId") { spaces.setArchived(spaceId, target) }
                .onSuccess { form.update { it.copy(archiveTarget = null, savingArchive = false, gone = true) } }
                .onFailure { form.update { it.copy(savingArchive = false, archiveFailed = true) } }
        }
    }

    /** Asks to confirm leaving the space, or deleting it for the owner. */
    fun confirmExit() {
        if (uiState.value.role != null && !uiState.value.readOnly) {
            form.update { it.copy(confirmingExit = true, exitFailed = false) }
        }
    }

    fun cancelExit() {
        if (!form.value.exiting) form.update { it.copy(confirmingExit = false, exitFailed = false) }
    }

    /** Deletes the space as its owner, or leaves it. The dialog stays open, saying so, if that fails. */
    fun exit() {
        val state = uiState.value
        if (!state.confirmingExit || state.exiting || state.readOnly) return
        val deletes = state.deletes
        form.update { it.copy(exiting = true, exitFailed = false) }
        viewModelScope.launch {
            attempt(if (deletes) "Deleting space $spaceId" else "Leaving space $spaceId") {
                if (deletes) spaces.deleteSpace(spaceId) else spaces.leaveSpace(spaceId)
            }
                .onSuccess { form.update { it.copy(exiting = false, confirmingExit = false, gone = true) } }
                .onFailure { form.update { it.copy(exiting = false, exitFailed = true) } }
        }
    }
}
