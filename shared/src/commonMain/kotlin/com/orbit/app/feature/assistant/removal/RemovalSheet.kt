package com.orbit.app.feature.assistant.removal

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.orbit.app.core.designsystem.component.OrbitErrorText
import com.orbit.app.core.designsystem.component.OrbitGroup
import com.orbit.app.core.designsystem.component.OrbitSheet
import com.orbit.app.core.designsystem.component.OrbitTaskRow
import com.orbit.app.feature.assistant.RemovalRow
import orbit.shared.generated.resources.Res
import orbit.shared.generated.resources.removal_confirm
import orbit.shared.generated.resources.removal_failed
import orbit.shared.generated.resources.removal_keep_named
import orbit.shared.generated.resources.removal_remove_named
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * Items proposed to delete, each with why, whether the assistant (#89) or Tidy up (#96) proposes them: the user unticks
 * what stays and confirms the rest. [body] says what they are, or why there are none, and [notice] goes under it.
 */
@Composable
internal fun RemovalSheet(
    title: String,
    body: String,
    closeDescription: String,
    rows: List<RemovalRow>,
    toDelete: Int,
    canDelete: Boolean,
    deleting: Boolean,
    failed: Boolean,
    onToggle: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    notice: @Composable ColumnScope.() -> Unit = {},
) {
    OrbitSheet(
        title = title,
        closeDescription = closeDescription,
        onDismiss = onDismiss,
        modifier = modifier,
        confirmText = if (rows.isEmpty()) null else pluralStringResource(Res.plurals.removal_confirm, toDelete, toDelete),
        onConfirm = onConfirm,
        confirmEnabled = canDelete,
        danger = true,
        dismissEnabled = !deleting,
    ) {
        Text(body, style = MaterialTheme.typography.bodyLarge)
        notice()
        OrbitGroup(rows, key = { it.itemId }, modifier = Modifier.fillMaxWidth()) { row ->
            OrbitTaskRow(
                title = row.title,
                checked = row.ticked,
                onCheckedChange = { onToggle(row.itemId) },
                checkDescription = stringResource(
                    if (row.ticked) Res.string.removal_keep_named else Res.string.removal_remove_named,
                    row.title,
                ),
                onClick = { onToggle(row.itemId) },
                modifier = Modifier.fillMaxWidth(),
                summary = row.reason.ifBlank { null },
                enabled = !deleting,
            )
        }
        if (failed) OrbitErrorText(stringResource(Res.string.removal_failed))
    }
}
