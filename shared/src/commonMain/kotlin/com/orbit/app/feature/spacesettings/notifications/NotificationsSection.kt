package com.orbit.app.feature.spacesettings.notifications

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.orbit.app.core.designsystem.component.OrbitErrorState
import com.orbit.app.core.designsystem.component.OrbitErrorText
import com.orbit.app.core.designsystem.component.OrbitGroup
import com.orbit.app.core.designsystem.component.OrbitSectionHeader
import com.orbit.app.core.designsystem.component.OrbitSwitchRow
import com.orbit.app.domain.model.NotificationKind
import orbit.shared.generated.resources.Res
import orbit.shared.generated.resources.load_failed_body
import orbit.shared.generated.resources.retry
import orbit.shared.generated.resources.notifications_assignments
import orbit.shared.generated.resources.notifications_assignments_body
import orbit.shared.generated.resources.notifications_changes
import orbit.shared.generated.resources.notifications_changes_body
import orbit.shared.generated.resources.notifications_failed
import orbit.shared.generated.resources.notifications_load_failed
import orbit.shared.generated.resources.notifications_note
import orbit.shared.generated.resources.notifications_title
import org.jetbrains.compose.resources.stringResource

/**
 * The user's own notification switches in a space (#103): every member sees them, on a phone that receives pushes.
 * Nothing is drawn where it cannot (iOS), so there is no control for what does not exist.
 */
@Composable
internal fun NotificationsSection(viewModel: NotificationsViewModel, modifier: Modifier = Modifier) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    if (!state.available) return
    OrbitSectionHeader(stringResource(Res.string.notifications_title), modifier)
    OrbitGroup(NotificationKind.entries, key = { it.name }, modifier = modifier.fillMaxWidth()) { kind ->
        val changes = kind == NotificationKind.CHANGES
        OrbitSwitchRow(
            title = stringResource(
                if (changes) Res.string.notifications_changes else Res.string.notifications_assignments,
            ),
            supporting = stringResource(
                if (changes) Res.string.notifications_changes_body else Res.string.notifications_assignments_body,
            ),
            checked = if (changes) state.changes else state.assignments,
            onCheckedChange = { viewModel.toggle(kind) },
            enabled = state.enabled,
            modifier = Modifier.fillMaxWidth(),
        )
    }
    Text(stringResource(Res.string.notifications_note), style = MaterialTheme.typography.bodySmall)
    if (state.loadFailed) {
        OrbitErrorState(
            stringResource(Res.string.notifications_load_failed), stringResource(Res.string.load_failed_body),
            stringResource(Res.string.retry), viewModel::retry, Modifier.fillMaxWidth(),
        )
    }
    if (state.failed) OrbitErrorText(stringResource(Res.string.notifications_failed))
}
