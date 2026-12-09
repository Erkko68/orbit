package com.orbit.app.domain.repository

import kotlinx.coroutines.flow.Flow

enum class ContextualTip(val key: String) {
    ROTATION("rotation"),
    ITEM_COST("item_cost"),
    SETTLEMENT("settlement"),
}

interface ContextualTipRepository {
    fun observeDismissed(userId: String, tip: ContextualTip): Flow<Boolean>
    suspend fun dismiss(userId: String, tip: ContextualTip)
}
