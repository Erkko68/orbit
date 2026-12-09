package com.orbit.app.feature.item.checklist

import com.orbit.app.domain.model.Checklist
import com.orbit.app.domain.model.ChecklistEntry
import com.orbit.app.domain.model.ItemModules
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ChecklistDraftTest {
    private val milk = ChecklistEntry("a", "Milk", quantity = 2)
    private val bread = ChecklistEntry("b", "Bread", checked = true)

    @Test
    fun newEntryIsTypedClearedAndRestoredOnlyWhenEmpty() {
        val typed = ChecklistDraft().withNewEntry("Eggs")
        assertEquals("", typed.withoutNewEntry().newEntry)
        assertEquals("Eggs", typed.withoutNewEntry().restoringNewEntry("Eggs").newEntry)
        assertEquals("Jam", typed.withNewEntry("Jam").restoringNewEntry("Eggs").newEntry)
    }

    @Test
    fun editingAnEntryStartsFromItsValues() {
        val draft = ChecklistDraft().edit(milk)
        assertEquals(EntryDraft("a", "Milk", "2"), draft.editing)
        assertTrue(draft.canSaveEntry)
        assertNull(draft.closeEntry().editing)
        assertFalse(draft.closeEntry().canSaveEntry)
    }

    @Test
    fun entryNeedsATextAndAPositiveQuantity() {
        val draft = ChecklistDraft().edit(milk)
        assertFalse(draft.withText(" ").canSaveEntry)
        assertTrue(draft.withQuantity("").canSaveEntry)
        assertNull(draft.withQuantity("").editing?.quantityValue)
        for (bad in listOf("0", "-1", "x")) {
            assertTrue(draft.withQuantity(bad).editing?.quantityInvalid == true)
            assertFalse(draft.withQuantity(bad).canSaveEntry)
        }
        assertEquals(3, draft.withQuantity(" 3 ").editing?.quantityValue)
    }

    @Test
    fun typingWithoutAnEditorChangesNothing() {
        assertEquals(ChecklistDraft(), ChecklistDraft().withText("x").withQuantity("1"))
    }

    @Test
    fun leftComesFirstAndATickedEntryKeepsItsPlaceForAMoment() {
        val entries = listOf(milk.copy(checked = true), bread.copy(checked = false))
        assertEquals(listOf("b", "a"), ChecklistDraft().shown(entries).map { it.id })
        val settling = ChecklistDraft().ticked("a", false)
        assertEquals(listOf("a", "b"), settling.shown(entries).map { it.id })
        assertEquals(emptyMap(), settling.settled("a").settling)
    }

    @Test
    fun entriesAreEditedToggledAndAddedWithoutTouchingTheRest() {
        val entries = listOf(milk, bread)
        val edited = entries.edited(EntryDraft("a", " Oat milk ", ""))
        assertEquals(ChecklistEntry("a", "Oat milk", quantity = null), edited[0])
        assertEquals(bread, edited[1])
        assertTrue(entries.withChecked("a", true)[0].checked)
        assertFalse(entries.withChecked("b", false)[1].checked)
        assertEquals(entries, entries.withChecked("zzz", true))
        assertEquals(listOf(bread), entries.without("a"))
        val added = entries.added("Eggs", 2)
        assertEquals(ChecklistEntry("entry-2", "Eggs", order = 2), added.last())
    }

    @Test
    fun nextOrderFollowsTheLastEntry() {
        assertEquals(0, emptyList<ChecklistEntry>().nextOrder())
        assertEquals(2, listOf(milk, bread).nextOrder())
        assertEquals(8, listOf(milk.copy(order = 7)).nextOrder())
    }

    @Test
    fun modulesKeepTheirOtherPartsWhenEntriesChange() {
        val modules = ItemModules().with(Checklist(listOf(milk)))
        val changed = modules.withEntries { it + bread }
        assertEquals(listOf(milk, bread), changed.checklist?.entries)
    }
}
