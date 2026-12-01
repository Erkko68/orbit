package com.orbit.app.feature.spacetemplate

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.orbit.app.core.PlanDraft
import com.orbit.app.domain.model.SpaceTemplate
import com.orbit.app.domain.model.TemplateText
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import org.jetbrains.compose.resources.getString
import kotlin.time.Clock

/**
 * Starting a space from a template (#105). Choosing one only puts its plan on the review board, like the assistant's:
 * nothing is saved until the user confirms it there (#76).
 */
class SpaceTemplateViewModel(private val plan: PlanDraft) : ViewModel() {
    private val state = MutableStateFlow(SpaceTemplateUiState())

    val uiState: StateFlow<SpaceTemplateUiState> = state.asStateFlow()

    /** Proposes [template]'s plan, with its titles in the phone's language. */
    fun choose(template: SpaceTemplate) {
        viewModelScope.launch {
            val words = TemplateText.entries.associateWith { getString(it.resource()) }
            val today = Clock.System.todayIn(TimeZone.currentSystemDefault())
            plan.propose(template.plan(today, words::getValue))
            state.value = SpaceTemplateUiState(planReady = true)
        }
    }
}
