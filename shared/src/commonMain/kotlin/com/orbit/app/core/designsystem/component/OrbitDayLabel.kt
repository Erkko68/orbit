package com.orbit.app.core.designsystem.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.orbit.app.core.designsystem.theme.OrbitSpacing

/**
 * Opens the rows of one day in a list, such as "Tue 15": small words and a line to the edge, so the rows stay what is
 * seen first. [strong] is for today, and an [overdue] day goes in the error colour; its [label] has to say it is late.
 */
@Composable
fun OrbitDayLabel(label: String, modifier: Modifier = Modifier, strong: Boolean = false, overdue: Boolean = false) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier.padding(top = OrbitSpacing.md, bottom = OrbitSpacing.sm),
        horizontalArrangement = Arrangement.spacedBy(OrbitSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            modifier = Modifier.semantics { heading() },
            style = MaterialTheme.typography.labelLarge,
            color = when {
                overdue -> scheme.error
                strong -> scheme.onSurface
                else -> scheme.onSurfaceVariant
            },
        )
        HorizontalDivider(Modifier.weight(1f), color = scheme.outlineVariant)
    }
}
