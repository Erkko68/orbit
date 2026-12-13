package com.orbit.app.feature.spacesettings.notifications

/** The user's own notification switches in a space (#103). */
data class NotificationsUiState(
    /** This phone receives pushes at all. Without it (iOS, ADR 0019) the section is not shown. */
    val available: Boolean = false,
    /** The member has not arrived yet. */
    val loading: Boolean = true,
    /** Loading the member failed. Cleared by a retry. */
    val loadFailed: Boolean = false,
    val changes: Boolean = true,
    val assignments: Boolean = true,
    /** A write is under way: the switches wait for it. */
    val busy: Boolean = false,
    /** The last write failed. Cleared by the next attempt. */
    val failed: Boolean = false,
) {
    val enabled: Boolean get() = !loading && !loadFailed && !busy
}
