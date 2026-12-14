package com.orbit.app.core.designsystem.component

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.orbit.app.core.designsystem.theme.OrbitShape
import org.jetbrains.compose.resources.DrawableResource

/** One thing the user can do, as a row of an [OrbitActionGroup]. [title] also identifies it in its group. */
class OrbitAction(
    val title: String,
    val supporting: String,
    val icon: DrawableResource,
    val shape: OrbitShape,
    val onClick: () -> Unit,
    val danger: Boolean = false,
    val wrapText: Boolean = false,
)

/** What the user can do, as the rows of one [OrbitGroup]; nothing is drawn when there is none to do. */
@Composable
fun OrbitActionGroup(actions: List<OrbitAction>, modifier: Modifier = Modifier) {
    if (actions.isEmpty()) return
    OrbitGroup(actions, key = { it.title }, modifier = modifier) { action ->
        OrbitActionRow(
            title = action.title,
            supporting = action.supporting,
            icon = action.icon,
            shape = action.shape,
            danger = action.danger,
            wrapText = action.wrapText,
            onClick = action.onClick,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
