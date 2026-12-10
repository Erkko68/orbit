package com.orbit.app.feature.item.assignment

import com.orbit.app.domain.model.Assignment
import kotlin.test.*

class AssignmentDraftTest {
    @Test
    fun changesAreImmutableAndComposeWithinOneDraft() {
        val original = AssignmentDraft(Assignment.ToMembers(setOf("ana")))
        val changed = original.toggle("mika").toggleRotation(listOf("ana", "mika"))
            .move("mika", later = false).giveTurn("mika")
        assertEquals(Assignment.ToMembers(setOf("ana")), original.assignment)
        assertEquals(Assignment.Rotation(listOf("mika", "ana"), "mika"), changed.assignment)
        assertEquals(Assignment.Anyone, changed.toggleAnyone().assignment)
        assertNull(changed.toggleAnyone().toggleAnyone().assignment)
    }

    @Test
    fun invalidOrUnchangedRotationActionsKeepTheDraft() {
        val alone = AssignmentDraft(Assignment.ToMembers(setOf("ana")))
        assertEquals(alone, alone.toggleRotation(listOf("ana")))
        assertEquals(alone, alone.giveTurn("ana"))
        assertEquals(alone, alone.move("ana", later = false))
        val rotating = AssignmentDraft(Assignment.Rotation(listOf("ana", "mika"), "ana"))
        assertEquals(rotating, rotating.giveTurn("outsider"))
        assertEquals(rotating, rotating.giveTurn("ana"))
        assertEquals(rotating, rotating.move("ana", later = false))
        assertEquals(rotating, rotating.toggle("ana"))
    }
}
