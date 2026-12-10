package com.orbit.app.core.designsystem.component

import androidx.compose.runtime.Composable

/** Android's system Back; iOS uses its native navigation and the sheet's swipe dismissal. */
@Composable
internal expect fun OrbitBackHandler(enabled: Boolean = true, onBack: () -> Unit)
