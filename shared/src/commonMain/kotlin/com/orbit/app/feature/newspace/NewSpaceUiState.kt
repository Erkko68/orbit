package com.orbit.app.feature.newspace

import com.orbit.app.core.currencyChoices
import com.orbit.app.domain.model.CURRENCIES
import com.orbit.app.domain.model.DEFAULT_CURRENCY
import com.orbit.app.domain.model.JoinError
import com.orbit.app.feature.assistant.assistantUnavailable
import org.jetbrains.compose.resources.StringResource

data class NewSpaceUiState(
    val name: String = "",
    /** What the new space counts in: the phone's region's currency until the user picks another. */
    val currency: String = DEFAULT_CURRENCY,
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
    /** The assistant is turned on in the user's account (#112). */
    val assistantEnabled: Boolean = true,
) {
    /** Why the assistant's entry is disabled, or null when it opens. */
    val assistantUnavailable: StringResource? get() = assistantUnavailable(online, assistantEnabled)

    /** Any currency: a new space has no amounts to keep. */
    val currencyChoices: List<Pair<String, String>> get() = currencyChoices(CURRENCIES, currencyQuery)
    val canOpenAssistant: Boolean get() = assistantUnavailable == null && !creating && !joining
    val canCreate: Boolean get() = name.isNotBlank() && !creating
    val canJoin: Boolean get() = joinCode.isNotBlank() && !joining
}
