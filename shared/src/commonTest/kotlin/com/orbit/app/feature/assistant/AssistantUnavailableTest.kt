package com.orbit.app.feature.assistant

import orbit.shared.generated.resources.Res
import orbit.shared.generated.resources.assistant_off
import orbit.shared.generated.resources.assistant_offline
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AssistantUnavailableTest {
    @Test
    fun isAvailableWithAConnectionAndTheSwitchOn() {
        assertNull(assistantUnavailable(online = true, enabled = true))
    }

    @Test
    fun saysTheSwitchIsOffWhenThatIsTheOnlyReason() {
        assertEquals(Res.string.assistant_off, assistantUnavailable(online = true, enabled = false))
    }

    @Test
    fun saysTheConnectionFirstWhenBothAreMissing() {
        assertEquals(Res.string.assistant_offline, assistantUnavailable(online = false, enabled = true))
        assertEquals(Res.string.assistant_offline, assistantUnavailable(online = false, enabled = false))
    }
}
