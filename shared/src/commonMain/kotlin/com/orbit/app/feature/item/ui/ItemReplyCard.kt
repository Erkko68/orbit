package com.orbit.app.feature.item.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.orbit.app.core.designsystem.component.OrbitCard
import com.orbit.app.core.designsystem.component.OrbitTextButton
import com.orbit.app.core.designsystem.component.OrbitTonalButton
import com.orbit.app.core.designsystem.theme.OrbitSpacing
import com.orbit.app.feature.item.ItemUiState
import com.orbit.app.feature.item.ItemViewModel
import org.jetbrains.compose.resources.stringResource
import orbit.shared.generated.resources.Res
import orbit.shared.generated.resources.item_reply_accept
import orbit.shared.generated.resources.item_reply_accepted
import orbit.shared.generated.resources.item_reply_decline
import orbit.shared.generated.resources.item_reply_given
import orbit.shared.generated.resources.item_reply_given_unknown
import orbit.shared.generated.resources.item_reply_turn

/**
 * What the assignee is asked when someone else gave them the item: Accept and Decline (ADR 0025). A rotation's turn asks
 * nothing, so it only offers Decline.
 */
@Composable
internal fun ItemReplyCard(state: ItemUiState, viewModel: ItemViewModel, modifier: Modifier = Modifier) {
    OrbitCard(modifier) {
        Text(
            text = when {
                state.rotation != null -> stringResource(Res.string.item_reply_turn)
                !state.mustReply -> stringResource(Res.string.item_reply_accepted)
                state.assignerName != null -> stringResource(Res.string.item_reply_given, state.assignerName.orEmpty())
                else -> stringResource(Res.string.item_reply_given_unknown)
            },
            style = MaterialTheme.typography.titleMedium,
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(OrbitSpacing.sm)) {
            if (state.mustReply) {
                OrbitTonalButton(
                    text = stringResource(Res.string.item_reply_accept),
                    onClick = viewModel::acceptAssignment,
                    modifier = Modifier.weight(1f),
                    enabled = state.canReply,
                )
            }
            OrbitTextButton(
                text = stringResource(Res.string.item_reply_decline),
                onClick = viewModel::declineAssignment,
                modifier = Modifier.weight(1f),
                enabled = state.canReply && state.canDecline,
            )
        }
    }
}
