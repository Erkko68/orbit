package com.orbit.app.core.designsystem.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.UIKit.UIAccessibilityDarkerSystemColorsEnabled
import platform.UIKit.UIAccessibilityDarkerSystemColorsStatusDidChangeNotification

@Composable
internal actual fun isSystemHighContrast(): Boolean {
    var high by remember { mutableStateOf(UIAccessibilityDarkerSystemColorsEnabled()) }
    DisposableEffect(Unit) {
        val center = NSNotificationCenter.defaultCenter
        val observer = center.addObserverForName(
            UIAccessibilityDarkerSystemColorsStatusDidChangeNotification,
            null,
            NSOperationQueue.mainQueue,
        ) { _ -> high = UIAccessibilityDarkerSystemColorsEnabled() }
        onDispose { center.removeObserver(observer) }
    }
    return high
}
