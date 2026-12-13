package com.orbit.app.domain.usecase

import com.orbit.app.domain.model.Item
import com.orbit.app.domain.model.ItemStatus

/** An open entry of a list that a line of a receipt seems to have bought. */
data class BoughtEntry(val itemId: String, val itemTitle: String, val entryId: String, val text: String) {
    /** Tells it apart from the others in a sheet: an entry's id is only its own within its item. */
    val key: String get() = "$itemId/$entryId"
}

/**
 * The unticked entries of the open [items] that the receipt's [lineNames] seem to have bought: every word of the entry
 * is a word of a line, ignoring case and accents, so "leche" is on "LECHE ENTERA 1L" but "sal" is not on "salmón". An
 * entry with no words never matches. Only a suggestion: nothing is ticked until the user confirms it.
 */
fun matchBoughtEntries(lineNames: List<String>, items: List<Item>): List<BoughtEntry> {
    val lines = lineNames.map { it.foldedWords().toSet() }.filter { it.isNotEmpty() }
    if (lines.isEmpty()) return emptyList()
    return items.filter { it.status is ItemStatus.Open }.flatMap { item ->
        item.modules.checklist?.entries.orEmpty()
            .filter { !it.checked }
            .filter { entry ->
                val words = entry.text.foldedWords()
                words.isNotEmpty() && lines.any { line -> line.containsAll(words) }
            }
            .map { BoughtEntry(item.id, item.title, it.id, it.text) }
    }
}

private const val PLAIN = "aaaaaaeeeeiiiioooooouuuucn"
private const val ACCENTED = "áàâäãåéèêëíìîïóòôöõøúùûüçñ"

/** The words of the text: lower case, accents taken off, split at anything that is not a letter or a digit. */
private fun String.foldedWords(): List<String> =
    lowercase()
        .map { ACCENTED.indexOf(it).let { index -> if (index >= 0) PLAIN[index] else it } }
        .map { if (it.isLetterOrDigit()) it else ' ' }
        .joinToString("")
        .split(' ')
        .filter { it.isNotEmpty() }
