package com.orbit.app.domain.model

/**
 * What an item remembers about its assignment besides who has it (ADR 0025): who gave it, and how the members it was
 * given to answered. Stored next to the assignment, so it goes when the assignment does.
 */
data class AssignmentRecord(
    /** Who wrote the assignment. Null on items from before replies existed, which never ask for one. */
    val assignedBy: String? = null,
    /** The assignees who accepted. */
    val acceptedBy: Set<String> = emptySet(),
    /** Who declined and was not given the item again. */
    val declinedBy: Set<String> = emptySet(),
)
