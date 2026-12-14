package com.orbit.app.feature.tidyup

import com.orbit.app.domain.usecase.RemovalReason

/** An item that looks forgotten or repeated, why, and whether it is still ticked to go. */
data class TidyUpRow(val itemId: String, val title: String, val reason: RemovalReason, val ticked: Boolean)

/** What Tidy up proposes to delete (#96). Nothing is deleted until the user confirms what stays ticked. */
data class TidyUpUiState(
    val loading: Boolean = true,
    /** The space could not be read. Cleared by the next attempt. */
    val loadFailed: Boolean = false,
    val rows: List<TidyUpRow> = emptyList(),
    /** The ticked items are being deleted. */
    val deleting: Boolean = false,
    /** Deleting them failed: nothing was deleted. Cleared by the next attempt or tick. */
    val deleteFailed: Boolean = false,
    /** They were deleted: the sheet closes. */
    val removed: Boolean = false,
) {
    /** How many items confirming deletes. */
    val toDelete: Int get() = rows.count { it.ticked }

    val canDelete: Boolean get() = toDelete > 0 && !deleting
}
