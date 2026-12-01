package com.orbit.app.testing

import com.orbit.app.domain.repository.UndoRepository

/**
 * Remembers what was undone: the real one writes the opposite change to Firestore. The first [failures] undos fail, as
 * an unreachable server or a refusal by the rules would.
 */
class InMemoryUndoRepository(private var failures: Int = 0) : UndoRepository {
    /** The entries undone one by one, in order. */
    val undone = mutableListOf<String>()

    /** The assistant confirmations undone whole, in order. */
    val undonePlans = mutableListOf<String>()

    override suspend fun undo(spaceId: String, activityId: String) {
        fail()
        undone += activityId
    }

    override suspend fun undoPlan(spaceId: String, planId: String) {
        fail()
        undonePlans += planId
    }

    private fun fail() {
        if (failures > 0) {
            failures--
            error("The undo is out of reach")
        }
    }
}
