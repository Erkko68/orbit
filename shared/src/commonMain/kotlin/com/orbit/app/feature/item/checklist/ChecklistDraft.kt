package com.orbit.app.feature.item.checklist

import com.orbit.app.domain.model.Checklist
import com.orbit.app.domain.model.ChecklistEntry
import com.orbit.app.domain.model.ItemModules

/**
 * What the checklist holds on the screen besides its entries: the [newEntry] being typed, the entry being [editing] in
 * its sheet and the entries just ticked, which stay put a moment so the tick is seen before the row moves.
 */
data class ChecklistDraft(
    /** What is typed in the field that adds to the checklist. */
    val newEntry: String = "",
    val editing: EntryDraft? = null,
    /** Entries just ticked, by the state they had. */
    val settling: Map<String, Boolean> = emptyMap(),
) {
    val canSaveEntry: Boolean get() = editing?.canSave == true

    /** One list, what is left first. An entry just ticked keeps its place for a moment. */
    fun shown(entries: List<ChecklistEntry>): List<ChecklistEntry> = entries.sortedBy { settling[it.id] ?: it.checked }

    fun withNewEntry(text: String): ChecklistDraft = copy(newEntry = text)

    fun withoutNewEntry(): ChecklistDraft = copy(newEntry = "")

    /** Puts [text] back in the field, unless the user has typed something else since. */
    fun restoringNewEntry(text: String): ChecklistDraft = copy(newEntry = newEntry.ifEmpty { text })

    fun edit(entry: ChecklistEntry): ChecklistDraft = copy(editing = EntryDraft.of(entry))

    fun closeEntry(): ChecklistDraft = copy(editing = null)

    fun withText(text: String): ChecklistDraft = copy(editing = editing?.copy(text = text))

    fun withQuantity(quantity: String): ChecklistDraft = copy(editing = editing?.copy(quantity = quantity))

    fun ticked(entryId: String, wasChecked: Boolean): ChecklistDraft = copy(settling = settling + (entryId to wasChecked))

    fun settled(entryId: String): ChecklistDraft = copy(settling = settling - entryId)
}

/** An entry of the checklist being edited in its sheet. */
data class EntryDraft(
    val entryId: String,
    val text: String = "",
    val quantity: String = "",
) {
    val quantityValue: Int? get() = quantity.trim().takeIf { it.isNotEmpty() }?.toIntOrNull()
    val quantityInvalid: Boolean get() = quantity.isNotBlank() && (quantityValue?.let { it <= 0 } ?: true)
    val canSave: Boolean get() = text.isNotBlank() && !quantityInvalid

    companion object {
        fun of(entry: ChecklistEntry) = EntryDraft(entry.id, entry.text, entry.quantity?.toString().orEmpty())
    }
}

/** The modules with the checklist's entries changed by [change]. */
internal fun ItemModules.withEntries(change: (List<ChecklistEntry>) -> List<ChecklistEntry>): ItemModules =
    with(Checklist(change(checklist?.entries.orEmpty())))

/** The entries with the one [draft] edits rewritten: its trimmed text and its quantity. */
internal fun List<ChecklistEntry>.edited(draft: EntryDraft): List<ChecklistEntry> =
    map { if (it.id == draft.entryId) it.copy(text = draft.text.trim(), quantity = draft.quantityValue) else it }

/** The entries with [entryId] ticked, or unticked when [checked] is false. */
internal fun List<ChecklistEntry>.withChecked(entryId: String, checked: Boolean): List<ChecklistEntry> =
    map { if (it.id == entryId) it.copy(checked = checked) else it }

/** The entries without [entryId]. */
internal fun List<ChecklistEntry>.without(entryId: String): List<ChecklistEntry> = filterNot { it.id == entryId }

/** The entries with [text] added last, as the entry numbered [order]. */
internal fun List<ChecklistEntry>.added(text: String, order: Int): List<ChecklistEntry> =
    this + ChecklistEntry("entry-$order", text, order = order)

/** The place the next entry takes: after the last one. */
internal fun List<ChecklistEntry>.nextOrder(): Int =
    mapIndexed { index, entry -> entry.order ?: index }.maxOrNull()?.plus(1) ?: 0
