package com.orbit.app.feature.item.effort

import com.orbit.app.domain.model.Effort
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

class EffortDraftTest {
    @Test
    fun opensOnWhatTheItemHasThenOnItsDurationThenOnNothing() {
        assertEquals(EffortDraft(1, 30), EffortDraft.of(Effort(90), 45.minutes))
        assertEquals(EffortDraft(0, 45), EffortDraft.of(null, 45.minutes))
        assertEquals(EffortDraft(), EffortDraft.of(null, null))
        assertEquals(EffortDraft(), EffortDraft.of(null, 200.hours))
    }

    @Test
    fun theWheelsAddUpToMinutes() {
        assertEquals(Effort(135), EffortDraft().withHours(2).withMinutes(15).toEffort())
        assertEquals(Effort(90), EffortDraft(0, 90).toEffort())
    }

    @Test
    fun pickingAfterRemovingKeepsTheEffort() {
        val removing = EffortDraft(0, 20).remove()
        assertTrue(removing.removing)
        assertNull(removing.toEffort())
        assertTrue(removing.canSave)
        val picked = removing.withMinutes(40)
        assertFalse(picked.removing)
        assertEquals(Effort(40), picked.toEffort())
        assertFalse(removing.withHours(1).removing)
    }

    @Test
    fun cannotSaveNoTime() {
        assertFalse(EffortDraft().canSave)
        assertTrue(EffortDraft(0, 1).canSave)
        assertTrue(EffortDraft(99, 99).canSave)
    }
}
