package com.orbit.app.testing

import com.orbit.app.domain.repository.ContextualTip
import com.orbit.app.domain.repository.ContextualTipRepository
import kotlinx.coroutines.flow.flow

internal class FailingContextualTipRepository(private val failRead: Boolean) : ContextualTipRepository {
    override fun observeDismissed(userId: String, tip: ContextualTip) = flow {
        check(!failRead) { "Could not read settings" }
        emit(false)
    }

    override suspend fun dismiss(userId: String, tip: ContextualTip) = error("Could not write settings")
}
