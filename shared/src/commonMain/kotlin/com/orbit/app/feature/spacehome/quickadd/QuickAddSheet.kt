package com.orbit.app.feature.spacehome.quickadd

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.orbit.app.core.dateLabel
import com.orbit.app.core.designsystem.component.OrbitHeading
import com.orbit.app.core.designsystem.component.OrbitSheet
import com.orbit.app.core.designsystem.component.OrbitTextField
import com.orbit.app.core.designsystem.component.OrbitTonalButton
import com.orbit.app.domain.model.AssistantError
import com.orbit.app.feature.assistant.consent.RequireAiConsent
import com.orbit.app.feature.assistant.title
import orbit.shared.generated.resources.Res
import orbit.shared.generated.resources.close
import orbit.shared.generated.resources.quick_add
import orbit.shared.generated.resources.quick_add_action
import orbit.shared.generated.resources.quick_add_body
import orbit.shared.generated.resources.quick_add_by_hand
import orbit.shared.generated.resources.quick_add_error_disabled
import orbit.shared.generated.resources.quick_add_error_network
import orbit.shared.generated.resources.quick_add_error_quota
import orbit.shared.generated.resources.quick_add_error_quota_until
import orbit.shared.generated.resources.quick_add_error_unavailable
import orbit.shared.generated.resources.quick_add_error_unknown
import orbit.shared.generated.resources.quick_add_nothing
import orbit.shared.generated.resources.quick_add_placeholder
import orbit.shared.generated.resources.quick_add_sending
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/**
 * Quick add in [spaceId] (#93): the user writes one line and the assistant turns it into items, shown for review
 * through [onResult]. The consent notice comes first (#71). The manual path, [onAddByHand], is there when the user
 * declines it or the assistant cannot help.
 */
@Composable
internal fun QuickAddSheet(
    spaceId: String,
    onDismiss: () -> Unit,
    onAddByHand: () -> Unit,
    onResult: (QuickAddResult) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: QuickAddViewModel = koinViewModel(key = "quick-add-$spaceId") { parametersOf(spaceId) },
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val currentOnResult by rememberUpdatedState(onResult)
    LaunchedEffect(state.result) {
        state.result?.let { result ->
            viewModel.reset()
            currentOnResult(result)
        }
    }
    if (!state.consented) {
        RequireAiConsent(onResult = { accepted -> if (accepted) viewModel.onConsent() else onAddByHand() })
        return
    }
    OrbitSheet(
        title = stringResource(Res.string.quick_add),
        closeDescription = stringResource(Res.string.close),
        onDismiss = { viewModel.reset(); onDismiss() },
        modifier = modifier,
        confirmText = stringResource(if (state.sending) Res.string.quick_add_sending else Res.string.quick_add_action),
        confirmEnabled = state.canSend,
        onConfirm = viewModel::send,
    ) {
        Text(stringResource(Res.string.quick_add_body), style = MaterialTheme.typography.bodyMedium)
        OrbitTextField(
            value = state.text,
            onValueChange = viewModel::onTextChange,
            placeholder = stringResource(Res.string.quick_add_placeholder),
            modifier = Modifier.fillMaxWidth(),
            enabled = !state.sending,
        )
        state.error?.let { error ->
            OrbitHeading(
                title = stringResource(error.title()),
                subtitle = state.quotaResetsOn?.let { stringResource(Res.string.quick_add_error_quota_until, dateLabel(it)) }
                    ?: stringResource(error.quickAddMessage()),
                titleColor = MaterialTheme.colorScheme.error,
            )
        }
        if (state.nothingFound) {
            Text(stringResource(Res.string.quick_add_nothing), style = MaterialTheme.typography.bodyMedium)
        }
        if (state.offersManual) {
            OrbitTonalButton(stringResource(Res.string.quick_add_by_hand), onAddByHand, Modifier.fillMaxWidth())
        }
    }
}

private fun AssistantError.quickAddMessage(): StringResource = when (this) {
    AssistantError.NETWORK -> Res.string.quick_add_error_network
    AssistantError.QUOTA_EXCEEDED -> Res.string.quick_add_error_quota
    AssistantError.DISABLED -> Res.string.quick_add_error_disabled
    AssistantError.UNAVAILABLE -> Res.string.quick_add_error_unavailable
    AssistantError.UNKNOWN -> Res.string.quick_add_error_unknown
}
