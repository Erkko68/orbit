package com.orbit.app.feature.spacesettings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.orbit.app.core.attempt
import com.orbit.app.core.orOnFailure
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
            role = members.firstOrNull { it.userId == user?.id }?.role,
            spaceName = space?.name.orEmpty(),
            currency = space?.currency,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SpaceSettingsUiState())

    /** Opens the rename sheet on the name as saved, for an owner or admin. */
    fun openCurrency() {
        val state = uiState.value
        if (state.canEdit && state.currency != null) form.update {
            it.copy(
                pickingCurrency = true,
                currencyDraft = state.currency,
                currencyQuery = "",
                currencyFailed = false,
                currencyPrecisionFailed = false
            )
        }
    }

    fun dismissCurrency() = form.update { if (it.savingCurrency) it else it.copy(pickingCurrency = false) }
    fun searchCurrency(query: String) = form.update { it.copy(currencyQuery = query) }
    fun selectCurrency(currency: com.orbit.app.domain.model.SpaceCurrency) = form.update {
        if (it.savingCurrency) it else it.copy(
            currencyDraft = currency,
            currencyFailed = false,
            currencyPrecisionFailed = false
        )
    }

    fun saveCurrency() {
        val state = uiState.value
        if (!state.canSaveCurrency || form.value.savingCurrency) return
        val currency = state.currencyDraft ?: return
        form.update { it.copy(savingCurrency = true, currencyFailed = false, currencyPrecisionFailed = false) }
        viewModelScope.launch {
            attempt("Saving currency of space $spaceId") { spaces.changeCurrency(spaceId, currency) }
                .onSuccess { form.update { it.copy(savingCurrency = false, pickingCurrency = false) } }
                .onFailure { failure ->
                    form.update {
                        it.copy(
                            savingCurrency = false,
                            currencyPrecisionFailed = failure is com.orbit.app.domain.model.CurrencyPrecisionException,
                            currencyFailed = failure !is com.orbit.app.domain.model.CurrencyPrecisionException
                        )
                    }
                }
        }
    }

    fun openRename() {
        val state = uiState.value
        if (state.canEdit) form.update { it.copy(renaming = true, nameDraft = state.spaceName, failed = false) }
    }

    /** Closes the rename sheet and forgets what was typed, unless the save is still running. */
    fun dismissRename() =
        form.update { if (it.saving) it else it.copy(renaming = false, nameDraft = null, failed = false) }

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

    /** Asks to confirm leaving the space, or deleting it for the owner. */
    fun confirmExit() {
        if (uiState.value.role != null) form.update { it.copy(confirmingExit = true, exitFailed = false) }
    }

    fun cancelExit() {
        if (!form.value.exiting) form.update { it.copy(confirmingExit = false, exitFailed = false) }
    }

    /** Deletes the space as its owner, or leaves it. The dialog stays open, saying so, if that fails. */
    fun exit() {
        val state = uiState.value
        if (!state.confirmingExit || state.exiting) return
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
