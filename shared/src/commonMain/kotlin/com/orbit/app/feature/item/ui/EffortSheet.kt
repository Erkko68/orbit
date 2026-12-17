package com.orbit.app.feature.item.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.orbit.app.core.designsystem.component.OrbitErrorText
import com.orbit.app.core.designsystem.component.OrbitSheet
import com.orbit.app.core.designsystem.component.OrbitTimeWheel
import com.orbit.app.core.designsystem.component.OrbitTonalButton
import com.orbit.app.feature.item.ItemUiState
import com.orbit.app.feature.item.ItemViewModel
import orbit.shared.generated.resources.Res
import orbit.shared.generated.resources.close
import orbit.shared.generated.resources.duration_unit_hours
import orbit.shared.generated.resources.duration_unit_minutes
import orbit.shared.generated.resources.effort_body
import orbit.shared.generated.resources.effort_remove
import orbit.shared.generated.resources.effort_save
import orbit.shared.generated.resources.effort_title
import orbit.shared.generated.resources.item_action_failed
import org.jetbrains.compose.resources.stringResource

/** The optional effort module: how long the item takes, on the same time wheel as its duration (ADR 0029). */
@Composable
internal fun EffortSheet(state: ItemUiState, viewModel: ItemViewModel) {
    val draft = state.effortDraft ?: return
    OrbitSheet(
        title = stringResource(Res.string.effort_title),
        closeDescription = stringResource(Res.string.close),
        dismissEnabled = !state.submitting,
        onDismiss = viewModel::dismissEffort,
        confirmText = stringResource(Res.string.effort_save),
        onConfirm = viewModel::saveEffort,
        confirmEnabled = state.canSaveEffort,
    ) {
        Text(stringResource(Res.string.effort_body), style = MaterialTheme.typography.bodyMedium)
        OrbitTimeWheel(
            hours = draft.hours,
            minutes = draft.minutes,
            onHoursChange = viewModel::onEffortHoursChange,
            onMinutesChange = viewModel::onEffortMinutesChange,
            hoursLabel = stringResource(Res.string.duration_unit_hours),
            minutesLabel = stringResource(Res.string.duration_unit_minutes),
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
        if (state.effort != null) {
            OrbitTonalButton(
                stringResource(Res.string.effort_remove), viewModel::clearEffort,
                Modifier.fillMaxWidth(), enabled = state.canSubmit && !draft.removing,
            )
        }
        if (state.failed) OrbitErrorText(stringResource(Res.string.item_action_failed))
    }
}
