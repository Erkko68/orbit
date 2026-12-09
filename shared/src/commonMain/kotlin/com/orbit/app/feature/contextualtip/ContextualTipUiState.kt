package com.orbit.app.feature.contextualtip

/** A contextual tip's card: shown for a signed-in user who has not dismissed it, with its dismissal in progress. */
data class ContextualTipUiState(
    internal val userId: String? = null,
    val dismissing: Boolean = false,
    val dismissFailed: Boolean = false,
) {
    val visible: Boolean get() = userId != null
}
