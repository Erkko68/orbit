package com.orbit.app.data.repository

import com.orbit.app.data.mapper.mapMember
import com.orbit.app.data.mapper.notificationField
import com.orbit.app.domain.model.Member
import com.orbit.app.domain.model.NotificationKind
import com.orbit.app.domain.model.User
import com.orbit.app.domain.repository.AuthRepository
import dev.gitlive.firebase.firestore.DocumentSnapshot
import dev.gitlive.firebase.firestore.FirebaseFirestoreException
import dev.gitlive.firebase.firestore.FirestoreExceptionCode
import dev.gitlive.firebase.firestore.ServerTimestampBehavior
import dev.gitlive.firebase.firestore.Timestamp
import dev.gitlive.firebase.firestore.code
import kotlinx.coroutines.flow.first
import kotlin.time.Instant

/* The collections of ADR 0002. */
internal const val USERS = "users"
internal const val SPACES = "spaces"
internal const val MEMBERS = "members"
internal const val ITEMS = "items"
internal const val EXPENSES = "expenses"
internal const val COMPLETIONS = "completions"
internal const val INVITATIONS = "invitations"
internal const val ACTIVITY = "activity"

/* Fields that more than one repository reads or writes. */
internal const val MODULES = "modules"
internal const val STATUS = "status"
internal const val COMPLETED_BY = "completedBy"
internal const val COST_EXPENSE_ID = "costExpenseId"
internal const val EFFORT_RECORDED = "effortRecorded"
internal const val CUSTOM_ALLOCATION = "customAllocation"

/**
 * A field of the document, or null when it is missing or not of the type asked for. A dotted [name]
 * reads a nested field. Read timestamps with [ServerTimestampBehavior.ESTIMATE]: one still pending
 * offline is then the local estimate instead of missing (ADR 0002).
 */
internal inline fun <reified T> DocumentSnapshot.field(
    name: String,
    serverTimestampBehavior: ServerTimestampBehavior = ServerTimestampBehavior.NONE,
): T? =
    try {
        get<T?>(name, serverTimestampBehavior)
    } catch (_: Exception) {
        null
    }

/** A timestamp field as an instant. One still pending offline is the local estimate, not missing (ADR 0002). */
internal fun DocumentSnapshot.instant(name: String): Instant? =
    field<Timestamp>(name, ServerTimestampBehavior.ESTIMATE)?.let {
        Instant.fromEpochSeconds(it.seconds, it.nanoseconds)
    }

/** The security rules refused the request. */
internal fun Throwable.isRefusedByTheRules(): Boolean =
    this is FirebaseFirestoreException && code == FirestoreExceptionCode.PERMISSION_DENIED

/** The signed-in user, for a write made as them. Throws when signed out. */
internal suspend fun AuthRepository.requireUser(): User = checkNotNull(session.first()) { "Not signed in" }

/** A member document, which the space's members and a rotation's turn both read. The document id is the uid. */
internal fun DocumentSnapshot.toMember(): Member = mapMember(
    userId = id,
    displayName = field("displayName"),
    photoUrl = field("photoUrl"),
    role = field("role"),
    awayFrom = field("awayFrom"),
    awayUntil = field("awayUntil"),
    notifications = NotificationKind.entries.associateWith { field<Boolean>(notificationField(it)) },
)
