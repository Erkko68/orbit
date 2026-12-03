package com.orbit.app.core.designsystem.component

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** An independent choice in a group, using the same check as the rest of Orbit. Labels may wrap. */
@Composable
fun OrbitChoiceRow(
    title: String,
    checked: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    OrbitGroupRow(modifier, onClick = onClick.takeIf { enabled }) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        OrbitCheck(checked, { onClick() }, title, compact = true, enabled = enabled)
    }
}
