package com.orbit.app.core.designsystem.theme

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally

/**
 * Motion tokens mirroring M3 Expressive springs. `MotionScheme.expressive()` is internal in stable
 * material3 1.9.0; switch to `MaterialTheme(motionScheme = ...)` once it ships stable.
 */
object OrbitMotion {
    /** Position, size and shape changes. */
    fun <T> spatial(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.8f, stiffness = 380f)

    /** Color and opacity changes (no overshoot). */
    fun <T> effects(): FiniteAnimationSpec<T> = spring(dampingRatio = 1f, stiffness = 1600f)

    /** A screen pushed on the stack comes in from the end, over the one it leaves sliding a little the other way. */
    fun push(): EnterTransition = slideInHorizontally(spatial()) { it / PUSH_SHARE } + fadeIn(effects())

    fun pushAway(): ExitTransition = slideOutHorizontally(spatial()) { -it / PUSH_SHARE } + fadeOut(effects())

    /** Going back runs the push in reverse. */
    fun popBack(): EnterTransition = slideInHorizontally(spatial()) { -it / PUSH_SHARE } + fadeIn(effects())

    fun pop(): ExitTransition = slideOutHorizontally(spatial()) { it / PUSH_SHARE } + fadeOut(effects())

    /** How much of the screen's width a pushed screen travels: enough to say which way, little enough to stay calm. */
    private const val PUSH_SHARE = 5
}
