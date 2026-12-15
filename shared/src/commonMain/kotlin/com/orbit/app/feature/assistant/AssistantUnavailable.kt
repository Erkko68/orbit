package com.orbit.app.feature.assistant

import orbit.shared.generated.resources.Res
import orbit.shared.generated.resources.assistant_offline
import org.jetbrains.compose.resources.StringResource

/**
 * Why the assistant cannot be opened right now, to show under its entry, or null when it can: it needs a connection
 * (#63). Its consent is not a reason: the assistant asks for it when it opens (#112). The manual way stays open.
 */
fun assistantUnavailable(online: Boolean): StringResource? = if (online) null else Res.string.assistant_offline
