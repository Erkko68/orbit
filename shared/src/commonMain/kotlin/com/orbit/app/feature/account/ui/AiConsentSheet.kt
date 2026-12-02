package com.orbit.app.feature.account.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.orbit.app.core.designsystem.component.OrbitErrorText
import com.orbit.app.core.designsystem.component.OrbitSheet
import com.orbit.app.feature.account.AccountUiState
import com.orbit.app.feature.account.AccountViewModel
import orbit.shared.generated.resources.Res
import orbit.shared.generated.resources.account_ai_consent_title
import orbit.shared.generated.resources.account_ai_consent_withdraw
import orbit.shared.generated.resources.account_ai_consent_withdraw_warning
import orbit.shared.generated.resources.ai_consent_accept
import orbit.shared.generated.resources.ai_consent_body
import orbit.shared.generated.resources.ai_consent_nothing_saved
import orbit.shared.generated.resources.close
import org.jetbrains.compose.resources.stringResource

/**
 * The notice the assistant asks about on first use (#71), shown in the account: accepting turns the assistant on, and
 * withdrawing a consent already given turns it off and asks again the next time (#112). A failure stays in the sheet.
 */
@Composable
internal fun AiConsentSheet(state: AccountUiState, viewModel: AccountViewModel) {
    OrbitSheet(
        title = stringResource(Res.string.account_ai_consent_title),
        closeDescription = stringResource(Res.string.close),
        onDismiss = viewModel::dismissDialog,
        confirmText = stringResource(if (state.aiConsent) Res.string.account_ai_consent_withdraw else Res.string.ai_consent_accept),
        onConfirm = if (state.aiConsent) viewModel::withdrawAiConsent else viewModel::acceptAiConsent,
        confirmEnabled = !state.submitting,
        danger = state.aiConsent,
    ) {
        Text(
            text = stringResource(Res.string.ai_consent_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = stringResource(
                if (state.aiConsent) Res.string.account_ai_consent_withdraw_warning else Res.string.ai_consent_nothing_saved,
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        state.dialogError?.let {
            OrbitErrorText(stringResource(it))
        }
    }
}
