package com.orbit.app.feature.newspace

import com.orbit.app.domain.model.JoinError

data class NewSpaceUiState(
    val name: String = "",
    val currency: com.orbit.app.domain.model.SpaceCurrency = com.orbit.app.core.deviceCurrency(),
    val pickingCurrency: Boolean = false,
    val currencyQuery: String = "",
    val creating: Boolean = false,
    /** The last create failed. Cleared by the next edit or attempt. */
    val createFailed: Boolean = false,
    /** What is typed or pasted in the join field: an invitation code or link. */
    val joinCode: String = "",
    val joining: Boolean = false,
    /** Why the last join did not work. Cleared by the next edit or attempt. */
    val joinError: JoinError? = null,
    /** The space the user just created or joined, which the screen opens. */
    val openSpaceId: String? = null,
    /** The phone has an internet connection, which the assistant needs (#63). */
    val online: Boolean = true,
) {
    val currencyOptions get() = com.orbit.app.feature.spacesettings.currency.currencyOptions(currencyQuery)
    val canOpenAssistant: Boolean get() = online && !creating && !joining
    val canCreate: Boolean get() = name.isNotBlank() && !creating
    val canJoin: Boolean get() = joinCode.isNotBlank() && !joining
}
