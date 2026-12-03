package com.orbit.app.feature.account.export

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.orbit.app.core.attempt
import com.orbit.app.core.share.JsonFileSharer
import com.orbit.app.domain.repository.ExportCategory
import com.orbit.app.domain.repository.PersonalDataRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Owns the export task and its choices independently of the account's authentication dialogs. */
class ExportDataViewModel(
    private val repository: PersonalDataRepository,
    private val sharer: JsonFileSharer,
) : ViewModel() {
    private val state = MutableStateFlow(ExportDataUiState())
    val uiState = state.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ExportDataUiState())
    private var job: Job? = null

    fun toggle(category: ExportCategory) = state.update {
        if (it.exporting) it else it.copy(
            selected = if (category in it.selected) it.selected - category else it.selected + category,
            failed = false,
            shared = false,
        )
    }

    fun export() {
        val before = state.value
        if (!before.canExport) return
        state.update { it.copy(exporting = true, failed = false, shared = false) }
        job = viewModelScope.launch {
            val result = attempt("Exporting personal data") {
                val contents = repository.export(before.selected)
                sharer.share(contents)
            }
            state.update { it.copy(exporting = false, failed = result.isFailure, shared = result.isSuccess) }
        }
    }

    /** Closing cancels unfinished reads; a later opening starts with every category selected. */
    fun dismiss() {
        job?.cancel()
        state.value = ExportDataUiState()
    }
}
