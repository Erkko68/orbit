package com.orbit.app.core.designsystem.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.semantics
import com.orbit.app.core.designsystem.theme.OrbitMotion
import com.orbit.app.core.designsystem.theme.OrbitSpacing
import orbit.shared.generated.resources.Res
import orbit.shared.generated.resources.ic_expand_more
import org.jetbrains.compose.resources.painterResource

/**
 * An item as a row of an [OrbitGroup] that opens in place, so nothing happens to it from a closed list: its [title]
 * over its [label], and the [faces] of who has it. A tap calls [onToggle], and while [expanded] the row shows [details]
 * under them, such as the description and its actions. A [done] one is tinted, and an [overdue] one paints its [label]
 * in the error colour; what is around it says it is late too. [warnings] go under it.
 */
@Composable
fun OrbitExpandableRow(
    title: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    faces: List<OrbitFace> = emptyList(),
    done: Boolean = false,
    overdue: Boolean = false,
    warnings: List<String> = emptyList(),
    details: @Composable ColumnScope.() -> Unit,
) {
    val turn by animateFloatAsState(if (expanded) 180f else 0f, OrbitMotion.spatial())
    OrbitGroupRow(
        modifier.semantics {
            if (expanded) collapse { onToggle(); true } else expand { onToggle(); true }
        },
        onClick = onToggle,
        done = done,
        below = {
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(OrbitMotion.spatial()) + fadeIn(OrbitMotion.effects()),
                exit = shrinkVertically(OrbitMotion.spatial()) + fadeOut(OrbitMotion.effects()),
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(start = OrbitSpacing.md, end = OrbitSpacing.md, bottom = OrbitSpacing.md),
                    verticalArrangement = Arrangement.spacedBy(OrbitSpacing.md),
                    content = details,
                )
            }
        },
    ) {
        TaskWords(title, label, done, overdue, Modifier.weight(1f), warnings = warnings)
        if (faces.isNotEmpty()) OrbitFaceStack(faces)
        Icon(
            painter = painterResource(Res.drawable.ic_expand_more),
            contentDescription = null,
            modifier = Modifier.padding(end = OrbitSpacing.xs).rotate(turn),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
