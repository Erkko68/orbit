package com.orbit.app.feature.assistant

import orbit.shared.generated.resources.Res
import orbit.shared.generated.resources.assistant_off
import orbit.shared.generated.resources.assistant_offline
import org.jetbrains.compose.resources.StringResource

/**
 * Why the assistant cannot be opened right now, to show under its entry, or null when it can. It needs a connection
 * (#63) and the switch in the user's account turned on (#112). With neither, the connection is what to fix first.
 * The manual way stays open in both cases.
 */
fun assistantUnavailable(online: Boolean, enabled: Boolean): StringResource? = when {
    !online -> Res.string.assistant_offline
    !enabled -> Res.string.assistant_off
    else -> null
}
