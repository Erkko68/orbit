package com.orbit.app.core.designsystem.component

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.orbit.app.core.designsystem.theme.Ink
import com.orbit.app.core.designsystem.theme.OrbitShape
import com.orbit.app.core.designsystem.theme.OrbitSpacing
import com.orbit.app.core.designsystem.theme.OrbitTheme

private const val MOST_FACES = 4
private val TouchTarget = 48.dp

/** A person as a face: their photo, or their [initials] on [color] in their [shape]. [name] says who it is. */
@Immutable
data class OrbitFace(
    val id: String,
    val name: String,
    val initials: String,
    val color: Color,
    val shape: OrbitShape,
    val photoUrl: String? = null,
    val contentColor: Color = Ink,
)

/**
 * Who is in something, standing still: up to four faces that overlap, and "+N" for the rest. In less room it shows
 * fewer, down to one face and its "+N", so the words beside it keep theirs. With [onClick] the whole stack is one
 * button, named by [clickLabel].
 */
@Composable
fun OrbitFaceStack(
    faces: List<OrbitFace>,
    modifier: Modifier = Modifier,
    size: OrbitAvatarSize = OrbitAvatarSize.Small,
    onClick: (() -> Unit)? = null,
    clickLabel: String? = null,
) {
    val tappable = if (onClick == null) {
        Modifier
    } else {
        Modifier
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClickLabel = clickLabel, role = Role.Button, onClick = onClick)
            .heightIn(min = TouchTarget)
            .padding(horizontal = OrbitSpacing.xs)
    }
    BoxWithConstraints(modifier) {
        val room = maxWidth - if (onClick == null) 0.dp else OrbitSpacing.xs * 2
        val most = minOf(faces.size, MOST_FACES)
        // The most faces that fit with the "+N" of the rest, and never fewer than one.
        val shown = if (constraints.hasBoundedWidth) {
            (most downTo 1).firstOrNull { stackWidth(size, it + if (faces.size > it) 1 else 0) <= room } ?: 1
        } else {
            most
        }
        val more = faces.size - shown
        Row(tappable, horizontalArrangement = Arrangement.spacedBy(-OrbitSpacing.xs), verticalAlignment = Alignment.CenterVertically) {
            for (face in faces.take(shown)) {
                OrbitAvatar(
                    initials = face.initials,
                    accent = face.color,
                    modifier = Modifier.semantics { contentDescription = face.name },
                    photoUrl = face.photoUrl,
                    contentColor = face.contentColor,
                    shape = face.shape,
                    size = size,
                )
            }
            if (more > 0) OrbitAvatar("+$more", Ink, contentColor = OrbitTheme.accent.vivid, size = size)
        }
    }
}

/** How wide [count] overlapping avatars are. */
private fun stackWidth(size: OrbitAvatarSize, count: Int): Dp = size.size * count - OrbitSpacing.xs * (count - 1)

/** The least a stack of [size] takes beside words: one face and its "+N". */
internal fun faceStackMinWidth(size: OrbitAvatarSize = OrbitAvatarSize.Small): Dp = stackWidth(size, 2)
