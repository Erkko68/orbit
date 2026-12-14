package com.orbit.app.feature.tidyup

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.orbit.app.core.dateLabel
import com.orbit.app.core.designsystem.component.OrbitTonalButton
import com.orbit.app.domain.usecase.FORGOTTEN_WEEKS
import com.orbit.app.domain.usecase.RemovalReason
import com.orbit.app.feature.assistant.RemovalRow
import com.orbit.app.feature.assistant.removal.RemovalSheet
import orbit.shared.generated.resources.Res
import orbit.shared.generated.resources.close
import orbit.shared.generated.resources.retry
import orbit.shared.generated.resources.tidy_up
import orbit.shared.generated.resources.tidy_up_body
import orbit.shared.generated.resources.tidy_up_duplicate
import orbit.shared.generated.resources.tidy_up_empty
import orbit.shared.generated.resources.tidy_up_load_failed
import orbit.shared.generated.resources.tidy_up_loading
import orbit.shared.generated.resources.tidy_up_overdue
import orbit.shared.generated.resources.tidy_up_unused
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/**
 * Tidy up in [spaceId] (#96): what looks forgotten or repeated, in the same review as a removal the assistant proposes.
 * It needs neither the assistant nor its consent. [onDismiss] closes it, also once the ticked items are deleted.
 */
@Composable
internal fun TidyUpSheet(
    spaceId: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: TidyUpViewModel = koinViewModel(key = "tidy-up-$spaceId") { parametersOf(spaceId) },
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    LaunchedEffect(state.removed) {
        if (state.removed) {
            viewModel.reset()
            currentOnDismiss()
        }
    }
    RemovalSheet(
        title = stringResource(Res.string.tidy_up),
        body = stringResource(
            when {
                state.loading -> Res.string.tidy_up_loading
                state.loadFailed -> Res.string.tidy_up_load_failed
                state.rows.isEmpty() -> Res.string.tidy_up_empty
                else -> Res.string.tidy_up_body
            },
        ),
        closeDescription = stringResource(Res.string.close),
        rows = state.rows.map { RemovalRow(it.itemId, it.title, it.reason.label(), it.ticked) },
        toDelete = state.toDelete,
        canDelete = state.canDelete,
        deleting = state.deleting,
        failed = state.deleteFailed,
        onToggle = viewModel::toggle,
        onConfirm = viewModel::confirm,
        onDismiss = { viewModel.reset(); onDismiss() },
        modifier = modifier,
    ) {
        if (state.loadFailed) {
            OrbitTonalButton(stringResource(Res.string.retry), viewModel::retry, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun RemovalReason.label(): String = when (this) {
    is RemovalReason.LongOverdue -> stringResource(Res.string.tidy_up_overdue, dateLabel(deadline))
    RemovalReason.Duplicate -> stringResource(Res.string.tidy_up_duplicate)
    RemovalReason.ForgottenList -> stringResource(Res.string.tidy_up_unused, FORGOTTEN_WEEKS)
}
