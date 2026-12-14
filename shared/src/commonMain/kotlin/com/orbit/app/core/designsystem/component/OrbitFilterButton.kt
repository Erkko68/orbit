package com.orbit.app.core.designsystem.component

import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.orbit.app.core.designsystem.theme.Ink
import com.orbit.app.core.designsystem.theme.OrbitTheme
import orbit.shared.generated.resources.Res
import orbit.shared.generated.resources.ic_filter

/**
 * The one button that opens a list's filters, raised on the page. With filters on it carries their [activeCount] as a
 * badge; [contentDescription] should say that count too, since the badge is only seen.
 */
@Composable
fun OrbitFilterButton(
    activeCount: Int,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BadgedBox(
        badge = {
            if (activeCount > 0) {
                Badge(containerColor = OrbitTheme.accent.fill, contentColor = Ink) { Text(activeCount.toString()) }
            }
        },
        modifier = modifier,
    ) {
        OrbitIconButton(Res.drawable.ic_filter, contentDescription, onClick, raised = true)
    }
}
