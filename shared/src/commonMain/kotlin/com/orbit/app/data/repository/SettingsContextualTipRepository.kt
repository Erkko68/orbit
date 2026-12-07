package com.orbit.app.data.repository

import com.orbit.app.domain.repository.ContextualTip
import com.orbit.app.domain.repository.ContextualTipRepository
import com.russhwolf.settings.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

class SettingsContextualTipRepository(private val settings: Settings) : ContextualTipRepository {
    private val changes = MutableStateFlow(0)

    override fun observeDismissed(userId: String, tip: ContextualTip) =
        changes.map { settings.getBoolean(key(userId, tip), false) }.distinctUntilChanged()

    override suspend fun dismiss(userId: String, tip: ContextualTip) {
        settings.putBoolean(key(userId, tip), true)
        changes.update { it + 1 }
    }

    private fun key(userId: String, tip: ContextualTip) = "contextual_tip.${tip.key}.$userId"
}
