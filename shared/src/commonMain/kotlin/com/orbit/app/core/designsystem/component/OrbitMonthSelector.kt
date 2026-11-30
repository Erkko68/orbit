package com.orbit.app.core.designsystem.component

import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import orbit.shared.generated.resources.Res
import orbit.shared.generated.resources.ic_chevron_left
import orbit.shared.generated.resources.ic_chevron_right

/** A labelled month with the same navigation controls as [OrbitMonth], without its day grid. */
@Composable
fun OrbitMonthSelector(
    title: String,
    previousLabel: String,
    onPrevious: () -> Unit,
    nextLabel: String,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        OrbitIconButton(Res.drawable.ic_chevron_left, previousLabel, onPrevious)
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        OrbitIconButton(Res.drawable.ic_chevron_right, nextLabel, onNext)
    }
}
