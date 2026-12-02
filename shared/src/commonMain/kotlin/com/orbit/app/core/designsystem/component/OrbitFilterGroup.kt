package com.orbit.app.core.designsystem.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.orbit.app.core.designsystem.theme.OrbitSpacing
import org.jetbrains.compose.resources.DrawableResource

/** Labelled choices wrap on compact screens and with large text, like the ledger's filters. */
@Composable
fun OrbitFilterGroup(
    title: String,
    options: List<OrbitFilterOption>,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(OrbitSpacing.xs)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(OrbitSpacing.xs)) {
            options.forEachIndexed { index, option ->
                OrbitFilterChip(option.label, option.selected, { onSelect(index) }, icon = option.icon)
            }
        }
    }
}

data class OrbitFilterOption(val label: String, val selected: Boolean, val icon: DrawableResource? = null)
