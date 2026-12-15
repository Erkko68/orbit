package com.orbit.app.core.designsystem.component

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.orbit.app.core.designsystem.theme.OrbitSpacing
import com.orbit.app.core.designsystem.theme.OrbitTheme

private val ActionHeight = 44.dp

/**
 * A payment that settles a balance: the [faces] of who pays and who gets it, the [sentence] ("You owe Ana") over its
 * [amount]. When the user is the one who pays, a small ink [action] ("Mark as paid") sits under the amount; without
 * one the row only says what is coming. [onPaid] only asks: the payment is recorded once it is confirmed.
 * [actionDescription] names the action for screen readers.
 */
@Composable
fun OrbitTransferRow(
    faces: List<OrbitFace>,
    sentence: String,
    amount: String,
    modifier: Modifier = Modifier,
    action: String? = null,
    actionDescription: String? = null,
    onPaid: () -> Unit = {},
    enabled: Boolean = true,
) {
    OrbitGroupRow(modifier) {
        OrbitFaceStack(faces)
        Column(Modifier.weight(1f).padding(vertical = OrbitSpacing.xs)) {
            Text(sentence, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(amount, style = OrbitTheme.data.large, color = MaterialTheme.colorScheme.onSurface)
            // Under the amount, not beside it: beside it the button took the width the sentence needs.
            if (action != null) {
                Button(
                    onClick = onPaid,
                    modifier = Modifier
                        .padding(top = OrbitSpacing.sm)
                        .heightIn(min = ActionHeight)
                        .semantics { contentDescription = actionDescription ?: action },
                    enabled = enabled,
                    shape = MaterialTheme.shapes.medium,
                    contentPadding = PaddingValues(horizontal = OrbitSpacing.md),
                ) { Text(action, style = MaterialTheme.typography.labelLarge) }
            }
        }
    }
}
