package com.orbit.app.feature.item.effort

import com.orbit.app.domain.model.Effort
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EffortDraftTest {
    @Test
    fun opensOnWhatTheItemHasOrOnOne() {
        assertEquals(1, EffortDraft.of(null).points)
        assertEquals(5, EffortDraft.of(Effort(5)).points)
    }

    @Test
    fun onlyTheChoicesCanBePicked() {
        assertEquals(EffortDraft(1), EffortDraft(1).select(0))
        assertEquals(EffortDraft(1), EffortDraft(1).select(Effort.POINTS.last + 1))
        assertEquals(EffortDraft(3), EffortDraft(1).select(3))
    }

    @Test
    fun pickingAfterRemovingKeepsTheEffort() {
        val removing = EffortDraft(2).remove()
        assertTrue(removing.removing)
        assertNull(removing.toEffort())
        assertTrue(removing.canSave)
        val picked = removing.select(4)
        assertFalse(picked.removing)
        assertEquals(Effort(4), picked.toEffort())
    }

    @Test
    fun cannotSaveAPointsOutsideTheChoices() {
        assertFalse(EffortDraft(0).canSave)
        assertTrue(EffortDraft(1).canSave)
    }
}
