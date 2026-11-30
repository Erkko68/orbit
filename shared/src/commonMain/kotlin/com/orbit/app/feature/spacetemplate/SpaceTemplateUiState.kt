package com.orbit.app.feature.spacetemplate

/** The choice of a template (#105). */
data class SpaceTemplateUiState(
    /** A template's plan is ready on the review board: the screen opens it. */
    val planReady: Boolean = false,
)
