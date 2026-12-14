package com.orbit.app.domain.usecase

import com.orbit.app.domain.model.Checklist
import com.orbit.app.domain.model.ChecklistEntry
import com.orbit.app.domain.model.Item
import com.orbit.app.domain.model.ItemModules
import com.orbit.app.domain.model.ItemStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

class MatchBoughtEntriesTest {
    private val at = Instant.fromEpochSeconds(0)

    private fun list(
        id: String,
        vararg entries: ChecklistEntry,
        status: ItemStatus = ItemStatus.Open,
    ) = Item(id, "List $id", null, status, "ana", at, ItemModules(checklist = Checklist(entries.toList())))

    private fun keys(lines: List<String>, vararg items: Item) =
        matchBoughtEntries(lines, items.toList()).map { it.key }

    @Test
    fun anEntryMatchesALineIgnoringCaseAndAccents() {
        val shopping = list("a", ChecklistEntry("e1", "Plátanos"), ChecklistEntry("e2", "LECHE"))
        assertEquals(listOf("a/e1", "a/e2"), keys(listOf("platanos 1,50", "leche"), shopping))
    }

    @Test
    fun everyWordOfTheEntryMustBeOnTheLineButNotTheOtherWayAround() {
        val shopping = list(
            "a",
            ChecklistEntry("e1", "leche"),
            ChecklistEntry("e2", "leche entera"),
            ChecklistEntry("e3", "leche de soja"),
        )
        assertEquals(listOf("a/e1", "a/e2"), keys(listOf("LECHE ENTERA 1L"), shopping))
    }

    @Test
    fun aWordIsNotFoundInsideAnother() {
        val shopping = list("a", ChecklistEntry("e1", "sal"), ChecklistEntry("e2", "pan"))
        assertEquals(emptyList(), keys(listOf("SALMON AHUMADO", "PANECILLO"), shopping))
    }

    @Test
    fun aTickedEntryAndACompletedListAreNotOffered() {
        val open = list("a", ChecklistEntry("e1", "leche", checked = true), ChecklistEntry("e2", "pan"))
        val done = list("b", ChecklistEntry("e1", "leche"), status = ItemStatus.Done("ana", at))
        assertEquals(listOf("a/e2"), keys(listOf("LECHE", "PAN"), open, done))
    }

    @Test
    fun entriesOfSeveralListsComeTogetherInTheOrderOfTheLists() {
        val first = list("a", ChecklistEntry("e1", "pan"))
        val second = list("b", ChecklistEntry("e1", "pan"), ChecklistEntry("e2", "queso"))
        val offered = matchBoughtEntries(listOf("pan", "queso"), listOf(first, second))
        assertEquals(listOf("a/e1", "b/e1", "b/e2"), offered.map { it.key })
        assertEquals("List b", offered[1].itemTitle)
    }

    @Test
    fun anItemWithoutAChecklistAndAnEntryWithoutWordsNeverMatch() {
        val bare = Item("c", "Bins", null, ItemStatus.Open, "ana", at)
        val blank = list("a", ChecklistEntry("e1", "  "), ChecklistEntry("e2", "..."))
        assertEquals(emptyList(), keys(listOf("PAN", "..."), bare, blank))
    }

    @Test
    fun aReceiptWithoutLinesOffersNothing() {
        assertEquals(emptyList(), keys(emptyList(), list("a", ChecklistEntry("e1", "pan"))))
        assertEquals(emptyList(), keys(listOf("  ", "--"), list("a", ChecklistEntry("e1", "pan"))))
    }

    @Test
    fun anEntryWithANumberMatchesThatNumber() {
        val shopping = list("a", ChecklistEntry("e1", "leche 1L"))
        assertEquals(listOf("a/e1"), keys(listOf("LECHE ENTERA 1L"), shopping))
        assertEquals(emptyList(), keys(listOf("LECHE ENTERA 6L"), shopping))
    }

    @Test
    fun theTildeOfANAndTheCedillaAreFoldedToo() {
        val shopping = list("a", ChecklistEntry("e1", "Piña"), ChecklistEntry("e2", "Maçã"))
        assertEquals(listOf("a/e1", "a/e2"), keys(listOf("PINA", "MACA"), shopping))
    }
}
