package com.orbit.app.domain.model

/**
 * What the owner and admins let the members of a space do (ADR 0022). The defaults are what members could do before
 * the switches existed. `firestore.rules` enforces the same table.
 */
data class Permissions(
    /** Create, edit, move and assign any item. Without it, a member plans only their own and does the rest. */
    val plan: Boolean = true,
    /** Add and edit expenses. Settling up and an item's cost need none. */
    val expenses: Boolean = true,
    /** Create and revoke the space's invitations. */
    val invite: Boolean = false,
) {
    /** What someone with [role] may do here: everything as the owner or an admin, nothing from outside the space. */
    fun forRole(role: Role?): Permissions = when {
        role == null -> Permissions(plan = false, expenses = false, invite = false)
        role.managesSpace -> Permissions(plan = true, expenses = true, invite = true)
        else -> this
    }
}

/** [userId] edits the whole item: they may plan for everyone, or they created it. */
fun Item.editableBy(userId: String?, may: Permissions): Boolean = userId != null && (may.plan || createdBy == userId)

/**
 * [userId] does the item, completing or reopening it and ticking or adding to its checklist: they edit it, or it is
 * theirs or no one's.
 */
fun Item.doableBy(userId: String?, may: Permissions): Boolean = editableBy(userId, may) ||
    userId != null && modules.assignment.let { it == null || it == Assignment.Anyone || modules.isAssignedTo(userId) }
