package com.orbit.app.core.designsystem.theme

import androidx.compose.runtime.Composable

/** Whether the phone asks for more contrast: Android's contrast level (14+), iOS's Increase Contrast. Follows changes. */
@Composable
internal expect fun isSystemHighContrast(): Boolean
