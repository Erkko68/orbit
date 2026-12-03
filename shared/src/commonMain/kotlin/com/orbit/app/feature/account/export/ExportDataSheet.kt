package com.orbit.app.feature.account.export

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.orbit.app.core.designsystem.component.OrbitErrorText
import com.orbit.app.core.designsystem.component.OrbitGroup
import com.orbit.app.core.designsystem.component.OrbitSheet
import com.orbit.app.core.designsystem.component.OrbitChoiceRow
import com.orbit.app.domain.repository.ExportCategory
import orbit.shared.generated.resources.*
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/** The scope is explained before handing any file to another app. */
@Composable
internal fun ExportDataSheet(
    onDismiss: () -> Unit,
    viewModel: ExportDataViewModel = koinViewModel(key = "account-export")
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    OrbitSheet(
        title = stringResource(Res.string.account_export),
        closeDescription = stringResource(Res.string.close),
        onDismiss = { viewModel.dismiss(); onDismiss() },
        confirmText = stringResource(if (state.exporting) Res.string.export_preparing else Res.string.export_action),
        confirmEnabled = state.canExport,
        onConfirm = viewModel::export,
    ) {
        Text(stringResource(Res.string.export_scope), style = MaterialTheme.typography.bodyMedium)
        Text(stringResource(Res.string.export_connection), style = MaterialTheme.typography.bodyMedium)
        OrbitGroup(ExportCategory.entries, key = { it }) { category ->
            val label = when (category) {
                ExportCategory.PROFILE -> Res.string.export_profile
                ExportCategory.MEMBERSHIPS -> Res.string.export_memberships
                ExportCategory.ITEMS -> Res.string.export_items
                ExportCategory.COMPLETIONS -> Res.string.export_completions
                ExportCategory.EXPENSES -> Res.string.export_expenses
            }
            OrbitChoiceRow(
                title = stringResource(label),
                checked = category in state.selected,
                onClick = { viewModel.toggle(category) },
                enabled = !state.exporting,
            )
        }
        if (state.failed) OrbitErrorText(stringResource(Res.string.export_failed))
        if (state.shared) Text(stringResource(Res.string.export_shared), style = MaterialTheme.typography.bodyMedium)
    }
}
