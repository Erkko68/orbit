package com.orbit.app.core.designsystem.component

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role

/**
 * A row of an [OrbitGroup] that turns something on or off: [title] over [supporting], and the switch. The whole row
 * toggles it. Without [enabled] it only shows the setting, for someone who may not change it.
 */
@Composable
fun OrbitSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    enabled: Boolean = true,
) {
    val scheme = MaterialTheme.colorScheme
    OrbitGroupRow(modifier.toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = scheme.onSurface)
            supporting?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            }
        }
        // The row toggles, so the switch only shows the state: one target, one announcement.
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}
