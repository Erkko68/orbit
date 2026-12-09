package com.orbit.app.core.designsystem.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.orbit.app.core.designsystem.theme.OrbitSpacing
import com.orbit.app.core.designsystem.theme.OrbitTheme
import orbit.shared.generated.resources.Res
import orbit.shared.generated.resources.ic_check
import org.jetbrains.compose.resources.painterResource

private val TimeWidth = 56.dp
private const val TITLE_LINES = 2

/**
 * An item on a calendar day, as an agenda lists it: the [time] first (or "All day"), then the [title] over a [label],
 * and the [faces] of who has it. The whole row is one target, [onClick], which opens the item: nothing is ticked from a
 * calendar. A [done] row is tinted, quiet and shows a tick in place of the time, so colour is not the only sign. An
 * [overdue] one paints its [label] in the error colour; the label still says why.
 */
@Composable
fun OrbitAgendaRow(
    time: String,
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    faces: List<OrbitFace> = emptyList(),
    done: Boolean = false,
    overdue: Boolean = false,
    doneDescription: String = "",
) {
    val scheme = MaterialTheme.colorScheme
    OrbitGroupRow(modifier.semantics(mergeDescendants = true) {}, onClick = onClick, done = done) {
        Box(Modifier.widthIn(min = TimeWidth)) {
            if (done) {
                Icon(painterResource(Res.drawable.ic_check), doneDescription, tint = scheme.onSurfaceVariant)
            } else {
                Text(time, style = OrbitTheme.data.small, color = scheme.onSurface)
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(OrbitSpacing.xs)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = if (done) scheme.onSurfaceVariant else scheme.onSurface,
                maxLines = TITLE_LINES,
                overflow = TextOverflow.Ellipsis,
            )
            label?.let {
                Text(
                    text = it,
                    style = OrbitTheme.data.small,
                    color = if (overdue) scheme.error else Color.Unspecified,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (faces.isNotEmpty()) OrbitFaceStack(faces)
    }
}
