package com.orbit.app.testing

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasScrollToNodeAction

/**
 * The list of the screen in view, not the pager that holds a space's destinations side by side, nor the list of a
 * destination the pager keeps beside it, off screen.
 */
fun hasVerticalScrollToNode(): SemanticsMatcher =
    hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange) and isInView()

/** Clipped by the pager, what sits on a destination off screen has no area left. */
fun isInView(): SemanticsMatcher = SemanticsMatcher("is in view") { !it.boundsInRoot.isEmpty }
