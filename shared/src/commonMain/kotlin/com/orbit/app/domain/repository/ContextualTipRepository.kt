package com.orbit.app.domain.repository

import com.orbit.app.domain.model.ContextualTip
import kotlinx.coroutines.flow.Flow

/** Which contextual tips a user has dismissed. A dismissed tip never comes back for that user. */
interface ContextualTipRepository {
    /** Emits whether [userId] has dismissed [tip], again each time it changes. */
    fun observeDismissed(userId: String, tip: ContextualTip): Flow<Boolean>

    /** Remembers that [userId] dismissed [tip]. */
    suspend fun dismiss(userId: String, tip: ContextualTip)
}
