package com.orbit.app.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.orbit.app.core.designsystem.theme.Ink
import com.orbit.app.core.designsystem.theme.OrbitSpacing
import com.orbit.app.core.designsystem.theme.OrbitTheme
import orbit.shared.generated.resources.Res
import orbit.shared.generated.resources.ic_chevron_left
import orbit.shared.generated.resources.ic_chevron_right

/**
 * A month's [title] with the buttons to the month before and after: the head of [OrbitMonth], and alone where no day is
 * picked. With [today], the day of the month it is, a small square with that number leads back to today, as Samsung's
 * calendar does: always there and the same size, so the title never moves. [todayLabel] names it for screen readers,
 * and [todayHighlighted] fills it in the accent when what is shown is not today.
 */
@Composable
fun OrbitMonthSelector(
    title: String,
    previousLabel: String,
    onPrevious: () -> Unit,
    nextLabel: String,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
    today: Int? = null,
    todayLabel: String = "",
    todayHighlighted: Boolean = false,
    onToday: () -> Unit = {},
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
        today?.let { TodayButton(it, todayLabel, todayHighlighted, onToday) }
        OrbitIconButton(Res.drawable.ic_chevron_left, previousLabel, onPrevious)
        OrbitIconButton(Res.drawable.ic_chevron_right, nextLabel, onNext)
    }
}

/** Today's number on a rounded square: tonal while today is in view, in the accent when the way back is needed. */
@Composable
private fun TodayButton(day: Int, label: String, highlighted: Boolean, onClick: () -> Unit) {
    val (fill, ink) = if (highlighted) {
        OrbitTheme.accent.fill to Ink
    } else {
        MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
    }
    IconButton(onClick, Modifier.semantics { contentDescription = label }) {
        Box(
            Modifier
                .clearAndSetSemantics {}
                .defaultMinSize(TodaySize, TodaySize)
                .background(fill, MaterialTheme.shapes.small)
                .padding(horizontal = OrbitSpacing.xs),
            contentAlignment = Alignment.Center,
        ) {
            Text(day.toString(), style = MaterialTheme.typography.labelLarge, color = ink)
        }
    }
}

private val TodaySize = 28.dp
