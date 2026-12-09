package com.orbit.app.core.designsystem.component

import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import orbit.shared.generated.resources.Res
import orbit.shared.generated.resources.ic_chevron_left
import orbit.shared.generated.resources.ic_chevron_right

/**
 * A month's [title] with the buttons to the month before and after: the head of [OrbitMonth], and alone where no day is
 * picked. With a [todayLabel] it also offers the way back to today.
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
    onToday: () -> Unit = {},
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
        todayLabel?.let { OrbitTextButton(it, onToday) }
        OrbitIconButton(Res.drawable.ic_chevron_left, previousLabel, onPrevious)
        OrbitIconButton(Res.drawable.ic_chevron_right, nextLabel, onNext)
    }
}
