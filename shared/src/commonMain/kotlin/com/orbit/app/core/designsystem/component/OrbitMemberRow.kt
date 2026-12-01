package com.orbit.app.core.designsystem.component

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * A person to pick in an [OrbitGroup]: their [face], their name and the check that says whether they are [checked].
 * Tapping the row or the check calls [onClick].
 */
@Composable
fun OrbitMemberRow(face: OrbitFace, checked: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    OrbitGroupRow(modifier, onClick = onClick) {
        OrbitAvatar(face.initials, face.color, photoUrl = face.photoUrl, shape = face.shape, size = OrbitAvatarSize.Medium)
        Text(face.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        OrbitCheck(checked, { onClick() }, face.name, compact = true)
    }
}
