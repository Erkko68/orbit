package com.orbit.app.feature.assistant

import orbit.shared.generated.resources.Res
import orbit.shared.generated.resources.assistant_offline
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AssistantUnavailableTest {
    @Test
    fun onlyTheConnectionKeepsTheAssistantClosed() {
        assertNull(assistantUnavailable(online = true))
        assertEquals(Res.string.assistant_offline, assistantUnavailable(online = false))
    }
}
