package com.orbit.app.core.designsystem.component

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.orbit.app.core.designsystem.theme.Ink
import com.orbit.app.core.designsystem.theme.OrbitSpacing
import com.orbit.app.core.designsystem.theme.OrbitTheme
import orbit.shared.generated.resources.Res
import orbit.shared.generated.resources.ic_chevron_left
import orbit.shared.generated.resources.ic_chevron_right

/**
 * A month's [title] with the buttons to the month before and after: the head of [OrbitMonth], and alone where no day is
 * picked. When [todayLabel] is supplied, a labeled button leads back to today. [todayHighlighted] gives it the
 * accent fill while another day or month is shown.
 */
@Composable
fun OrbitMonthSelector(
    title: String,
    previousLabel: String,
    onPrevious: () -> Unit,
    nextLabel: String,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
    todayLabel: String? = null,
    todayHighlighted: Boolean = false,
    onToday: () -> Unit = {},
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
        todayLabel?.let { TodayButton(it, todayHighlighted, onToday) }
        OrbitIconButton(Res.drawable.ic_chevron_left, previousLabel, onPrevious)
        OrbitIconButton(Res.drawable.ic_chevron_right, nextLabel, onNext)
    }
}

@Composable
private fun TodayButton(label: String, highlighted: Boolean, onClick: () -> Unit) {
    val (fill, ink) = if (highlighted) {
        OrbitTheme.accent.fill to Ink
    } else {
        MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
    }
    Button(
        onClick = onClick,
        modifier = Modifier.heightIn(min = ControlHeight),
        shape = MaterialTheme.shapes.medium,
        colors = ButtonDefaults.buttonColors(containerColor = fill, contentColor = ink),
        contentPadding = PaddingValues(horizontal = OrbitSpacing.sm),
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge)
    }
}
