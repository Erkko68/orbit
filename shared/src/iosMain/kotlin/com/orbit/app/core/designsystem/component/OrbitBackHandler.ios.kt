package com.orbit.app.core.designsystem.component

import androidx.compose.runtime.Composable

/** iOS has no system Back button. The sheet handles its close button and swipe itself, so nothing uses the parameters. */
@Suppress("kotlin:S1172")
@Composable
internal actual fun OrbitBackHandler(enabled: Boolean, onBack: () -> Unit) = Unit
