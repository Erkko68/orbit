package com.orbit.app.data.mapper

import com.orbit.app.domain.model.DEFAULT_CURRENCY
import com.orbit.app.domain.model.Member
import com.orbit.app.domain.model.NotificationKind
import com.orbit.app.domain.model.Permissions
import com.orbit.app.domain.model.Role
import com.orbit.app.domain.model.Space
import kotlinx.datetime.LocalDate
import dev.gitlive.firebase.firestore.Timestamp

/** A space's fields as read, each null when missing or not of the expected type. */
internal data class StoredSpace(
    val name: String? = null,
    val accent: Int? = null,
    val memberIds: List<String>? = null,
    val formerMembers: Map<String, String>? = null,
    val currency: String? = null,
    val permissions: Map<String, Boolean>? = null,
    val archived: Boolean? = null,
)

/**
 * A space from the fields of its document, or null when it has no name: a malformed document is
 * skipped by the caller instead of crashing the list.
 */
internal fun mapSpace(id: String, stored: StoredSpace): Space? = stored.name?.let {
    Space(
        id = id,
        name = it,
        accent = stored.accent ?: 0,
        memberIds = stored.memberIds.orEmpty(),
        formerMembers = stored.formerMembers.orEmpty(),
        currency = stored.currency ?: DEFAULT_CURRENCY,
        permissions = permissionsOf(stored.permissions.orEmpty()),
        archived = stored.archived == true,
    )
}

/** A missing switch keeps its default (ADR 0022). */
private fun permissionsOf(stored: Map<String, Boolean>): Permissions = Permissions().let {
    Permissions(
        plan = stored[PERMISSION_PLAN] ?: it.plan,
        expenses = stored[PERMISSION_EXPENSES] ?: it.expenses,
        invite = stored[PERMISSION_INVITE] ?: it.invite,
    )
}

/** A space's `permissions` map and its keys, as the rules name them. */
internal const val PERMISSIONS = "permissions"
internal const val PERMISSION_PLAN = "plan"
internal const val PERMISSION_EXPENSES = "expenses"
internal const val PERMISSION_INVITE = "invite"

/**
 * A member from the fields of its document. The document id is the user's uid.
 *
 * [notifications] holds each kind's stored switch as read. Only an explicit `false` turns a notice
 * off: a kind that is missing, `null` or unreadable is on, so a member who never touched the
 * switches gets every notice (#103).
 */
internal fun mapMember(
    userId: String,
    displayName: String?,
    photoUrl: String?,
    role: String?,
    awayFrom: String? = null,
    awayUntil: String? = null,
    notifications: Map<NotificationKind, Boolean?> = emptyMap(),
) = Member(
    userId = userId,
    displayName = displayName.orEmpty(),
    photoUrl = photoUrl,
    role = roleOf(role),
    awayFrom = dateOf(awayFrom),
    awayUntil = dateOf(awayUntil),
    notifyChanges = notifications[NotificationKind.CHANGES] != false,
    notifyAssignments = notifications[NotificationKind.ASSIGNMENTS] != false,
)

/** The field of a member document that holds whether [kind] is on (#103). */
internal fun notificationField(kind: NotificationKind): String = when (kind) {
    NotificationKind.CHANGES -> "notifyChanges"
    NotificationKind.ASSIGNMENTS -> "notifyAssignments"
}

/** A stored day, or none when it is missing or unreadable: a period needs both ends, and then one bad one hides it. */
private fun dateOf(date: String?): LocalDate? = try {
    date?.let(LocalDate::parse)
} catch (_: IllegalArgumentException) {
    null
}

/** The role as stored in a member document (ADR 0002). */
internal fun roleValue(role: Role): String = when (role) {
    Role.OWNER -> "owner"
    Role.ADMIN -> "admin"
    Role.MEMBER -> "member"
}

/** An unknown role, such as one written by a newer build, gets the least privilege. */
private fun roleOf(role: String?): Role = when (role) {
    "owner" -> Role.OWNER
    "admin" -> Role.ADMIN
    else -> Role.MEMBER
}

/** The new space: its only member is its creator. */
internal fun spaceDocument(name: String, accent: Int, currency: String, creatorId: String) = SpaceDocument(
    name = name,
    accent = accent,
    currency = currency,
    memberIds = listOf(creatorId),
    createdBy = creatorId,
    ownerId = creatorId,
    createdAt = Timestamp.ServerTimestamp,
)

/** The membership of someone who joined with the invitation [code]: a plain member. */
internal fun joiningMemberDocument(displayName: String, photoUrl: String?, code: String) = MemberDocument(
    role = "member",
    displayName = displayName,
    photoUrl = photoUrl,
    joinedAt = Timestamp.ServerTimestamp,
    invitationCode = code,
)

/** The creator's membership of the space they just made. */
internal fun ownerMemberDocument(displayName: String, photoUrl: String?) = MemberDocument(
    role = "owner",
    displayName = displayName,
    photoUrl = photoUrl,
    joinedAt = Timestamp.ServerTimestamp,
)
