package com.orbit.app.feature.contextualtip

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.orbit.app.core.designsystem.component.OrbitCard
import com.orbit.app.core.designsystem.component.OrbitErrorText
import com.orbit.app.core.designsystem.component.OrbitHeading
import com.orbit.app.core.designsystem.component.OrbitTextButton
import com.orbit.app.domain.model.ContextualTip
import orbit.shared.generated.resources.Res
import orbit.shared.generated.resources.tip_dismiss
import orbit.shared.generated.resources.tip_dismiss_failed
import orbit.shared.generated.resources.tip_item_cost_body
import orbit.shared.generated.resources.tip_item_cost_title
import orbit.shared.generated.resources.tip_rotation_body
import orbit.shared.generated.resources.tip_rotation_title
import orbit.shared.generated.resources.tip_settlement_body
import orbit.shared.generated.resources.tip_settlement_title
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** The card that explains [tip] once, with a button that dismisses it for good. It shows nothing once dismissed. */
@Composable
internal fun ContextualTipCard(
    tip: ContextualTip,
    modifier: Modifier = Modifier,
    viewModel: ContextualTipViewModel = koinViewModel(key = "contextual-tip-${tip.key}") { parametersOf(tip) },
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    if (!state.visible) return

    val (title, body) = when (tip) {
        ContextualTip.ROTATION -> Res.string.tip_rotation_title to Res.string.tip_rotation_body
        ContextualTip.ITEM_COST -> Res.string.tip_item_cost_title to Res.string.tip_item_cost_body
        ContextualTip.SETTLEMENT -> Res.string.tip_settlement_title to Res.string.tip_settlement_body
    }
    OrbitCard(modifier.fillMaxWidth()) {
        OrbitHeading(stringResource(title), stringResource(body))
        if (state.dismissFailed) OrbitErrorText(stringResource(Res.string.tip_dismiss_failed))
        OrbitTextButton(stringResource(Res.string.tip_dismiss), viewModel::dismiss, enabled = !state.dismissing)
    }
}
