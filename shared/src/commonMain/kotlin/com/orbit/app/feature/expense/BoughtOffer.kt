package com.orbit.app.feature.expense

import com.orbit.app.domain.usecase.BoughtEntry

/**
 * What a saved receipt seems to have bought (#100): the open [entries] of the space's lists that match its lines, and
 * which of them are [ticked], all of them to begin with. Nothing is ticked on the lists until the user confirms.
 * [applying] is the write in progress, and [failed] says a tick did not go through. [open] holds, for each list that
 * ticking its last entry finishes (ADR 0008), the entries it still has open: once they are all ticked it is completed.
 * A list with a planned cost is not there, because completing it would add its expense a second time (ADR 0014).
 */
data class BoughtOffer(
    val entries: List<BoughtEntry>,
    val ticked: Set<String> = entries.map { it.key }.toSet(),
    val applying: Boolean = false,
    val failed: Boolean = false,
    val open: Map<String, Set<String>> = emptyMap(),
)
