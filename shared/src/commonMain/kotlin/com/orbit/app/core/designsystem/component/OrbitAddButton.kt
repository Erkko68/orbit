package com.orbit.app.core.designsystem.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.orbit.app.core.designsystem.theme.Ink
import com.orbit.app.core.designsystem.theme.OrbitSpacing
import com.orbit.app.core.designsystem.theme.OrbitTheme
import orbit.shared.generated.resources.Res
import orbit.shared.generated.resources.ic_add
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

private val SecondarySize = 48.dp

/**
 * The one way to add something, floating in the same place on every screen: a pill in the accent that says what it
 * adds, [label], so one tap always adds and never opens a menu. A second way in, such as the assistant or a receipt, is
 * a small tonal button above it: [secondaryIcon], described by [secondaryDescription]. Pass it to [OrbitScreen].
 */
@Composable
fun OrbitAddButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    secondaryIcon: DrawableResource? = null,
    secondaryDescription: String = "",
    onSecondary: () -> Unit = {},
) {
    Column(
        modifier,
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(OrbitSpacing.md),
    ) {
        if (secondaryIcon != null) {
            FloatingActionButton(
                onClick = onSecondary,
                modifier = Modifier.size(SecondarySize),
                shape = MaterialTheme.shapes.medium,
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            ) {
                Icon(painterResource(secondaryIcon), secondaryDescription)
            }
        }
        ExtendedFloatingActionButton(
            text = { Text(label, style = MaterialTheme.typography.labelLarge) },
            // Material clears the text from semantics: the icon carries the label for screen readers.
            icon = { Icon(painterResource(Res.drawable.ic_add), contentDescription = label) },
            onClick = onClick,
            shape = MaterialTheme.shapes.large,
            containerColor = OrbitTheme.accent.fill,
            contentColor = Ink,
        )
    }
}
