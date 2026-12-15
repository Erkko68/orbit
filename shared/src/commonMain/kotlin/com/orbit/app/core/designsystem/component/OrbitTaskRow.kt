package com.orbit.app.core.designsystem.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.style.TextOverflow
import com.orbit.app.core.designsystem.theme.OrbitSpacing
import com.orbit.app.core.designsystem.theme.OrbitTheme

private const val TITLE_LINES = 2

/**
 * An item as a row of an [OrbitGroup], the same for a task and a list: the [OrbitCheck] first, then the [title], a line
 * of [summary] and [label] (when it is due, how far along a list is) one under the other, and the [faces] of who has it
 * at the end of the row.
 * [checkDescription] says what the check does for screen readers. A row that is [checked] is tinted and its title goes
 * quiet. An [overdue] one paints its [label] in the error colour; the label still says the date, so colour is not
 * the only sign.
 */
@Composable
fun OrbitTaskRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    checkDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    label: String? = null,
    faces: List<OrbitFace> = emptyList(),
    enabled: Boolean = true,
    overdue: Boolean = false,
    labelMaxLines: Int = 1,
    warnings: List<String> = emptyList(),
) {
    OrbitGroupRow(modifier, onClick = onClick, done = checked) {
        OrbitCheck(checked, onCheckedChange, checkDescription, enabled = enabled, compact = true)
        TaskWords(title, label, done = checked, overdue, Modifier.weight(1f), summary, labelMaxLines, warnings, faces)
    }
}

/**
 * What an item's row says: its title, quiet once [done], a line of [summary], its [label] and its [warnings], then the
 * [faces] of who has it at the end. The words are measured first: the faces take what they leave, never less than one
 * face and its "+N", so a crowd never hides what the item is.
 */
@Composable
internal fun TaskWords(
    title: String,
    label: String?,
    done: Boolean,
    overdue: Boolean,
    modifier: Modifier = Modifier,
    summary: String? = null,
    labelMaxLines: Int = 1,
    warnings: List<String> = emptyList(),
    faces: List<OrbitFace> = emptyList(),
) {
    Layout(
        content = {
            Words(title, label, done, overdue, summary, labelMaxLines, warnings)
            if (faces.isNotEmpty()) OrbitFaceStack(faces)
        },
        modifier = modifier,
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val gap = OrbitSpacing.md.roundToPx()
        val reserved = if (measurables.size > 1) faceStackMinWidth().roundToPx() + gap else 0
        val words = measurables[0].measure(loose.copy(maxWidth = (constraints.maxWidth - reserved).coerceAtLeast(0)))
        val stack = measurables.getOrNull(1)
            ?.measure(loose.copy(maxWidth = (constraints.maxWidth - words.width - gap).coerceAtLeast(0)))
        val height = maxOf(words.height, stack?.height ?: 0, constraints.minHeight)
        layout(constraints.maxWidth, height) {
            words.place(0, (height - words.height) / 2)
            stack?.place(constraints.maxWidth - stack.width, (height - stack.height) / 2)
        }
    }
}

@Composable
private fun Words(
    title: String,
    label: String?,
    done: Boolean,
    overdue: Boolean,
    summary: String?,
    labelMaxLines: Int,
    warnings: List<String>,
) {
    val scheme = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(OrbitSpacing.xs)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = if (done) scheme.onSurfaceVariant else scheme.onSurface,
            maxLines = TITLE_LINES,
            overflow = TextOverflow.Ellipsis,
        )
        summary?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        label?.let {
            Text(
                text = it,
                style = OrbitTheme.data.small,
                color = if (overdue) scheme.error else Color.Unspecified,
                maxLines = labelMaxLines,
                overflow = TextOverflow.Ellipsis,
            )
        }
        warnings.forEach { OrbitWarningText(it) }
    }
}
