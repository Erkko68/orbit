package com.orbit.app.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import com.orbit.app.core.designsystem.theme.OrbitSpacing

/**
 * One choice of a few, side by side on a panel, such as a view or whose things to show. The picked one, [selectedIndex],
 * is filled in ink; with none picked (a choice made somewhere else, such as one person in a sheet) all stay plain.
 */
@Composable
fun OrbitSegmentedButtons(
    options: List<String>,
    selectedIndex: Int?,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier
            .clip(MaterialTheme.shapes.large)
            .background(scheme.surfaceBright)
            .padding(OrbitSpacing.xs)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(OrbitSpacing.xs),
    ) {
        options.forEachIndexed { index, label ->
            val selected = index == selectedIndex
            Box(
                Modifier
                    .weight(1f)
                    .heightIn(min = ControlHeight - OrbitSpacing.sm)
                    .clip(MaterialTheme.shapes.medium)
                    .background(if (selected) scheme.primary else Color.Transparent)
                    .selectable(selected, role = Role.RadioButton, onClick = { onSelect(index) }),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    Modifier.padding(horizontal = OrbitSpacing.sm),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (selected) scheme.onPrimary else scheme.onSurface,
                )
            }
        }
    }
}
