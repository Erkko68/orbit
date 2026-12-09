package com.orbit.app.data.repository

import com.orbit.app.domain.model.ContextualTip
import com.orbit.app.domain.repository.ContextualTipRepository
import com.russhwolf.settings.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/**
 * Keeps the dismissed tips in the device's key-value settings, one key per user and tip: a tip is a local hint, so it
 * needs no Firestore round trip. [changes] makes a dismissal reach the observers, as `Settings` has no listener.
 */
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
