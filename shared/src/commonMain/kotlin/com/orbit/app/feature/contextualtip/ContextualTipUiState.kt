package com.orbit.app.feature.contextualtip

data class ContextualTipUiState(
    internal val userId: String? = null,
    val dismissing: Boolean = false,
    val dismissFailed: Boolean = false,
) {
    val visible: Boolean get() = userId != null
}
