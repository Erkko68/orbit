package com.orbit.app.data.repository

import co.touchlab.kermit.Logger
import com.orbit.app.data.mapper.joiningMemberDocument
import com.orbit.app.data.mapper.mapInvitation
import com.orbit.app.data.mapper.notificationField
import com.orbit.app.data.mapper.PERMISSIONS
import com.orbit.app.data.mapper.PERMISSION_EXPENSES
import com.orbit.app.data.mapper.PERMISSION_INVITE
import com.orbit.app.data.mapper.PERMISSION_PLAN
import com.orbit.app.data.mapper.StoredSpace
import com.orbit.app.data.mapper.mapSpace
import com.orbit.app.data.mapper.ownerMemberDocument
import com.orbit.app.data.mapper.roleValue
import com.orbit.app.data.mapper.spaceDocument
import com.orbit.app.domain.model.JoinError
import com.orbit.app.domain.model.JoinException
import com.orbit.app.domain.model.Member
import com.orbit.app.domain.model.NotificationKind
import com.orbit.app.domain.model.Permissions
import com.orbit.app.domain.model.isValidAway
import com.orbit.app.domain.model.Role
import com.orbit.app.domain.model.Space
import com.orbit.app.domain.repository.AuthRepository
import com.orbit.app.domain.repository.SpaceRepository
import dev.gitlive.firebase.firestore.DocumentSnapshot
import dev.gitlive.firebase.firestore.FieldPath
import dev.gitlive.firebase.firestore.FieldValue
import dev.gitlive.firebase.firestore.FirebaseFirestore
import dev.gitlive.firebase.firestore.Source
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.datetime.LocalDate
import kotlin.time.Clock

/**
 * Spaces and their members in Firestore (ADR 0002), read through live listeners. Firestore's offline
 * cache answers them first, so they work offline.
 */
class FirestoreSpaceRepository(
    private val auth: AuthRepository,
    private val firestore: FirebaseFirestore,
) : SpaceRepository {
    /** The spaces whose `memberIds` contain the signed-in user's uid. Empty when signed out. */
    override fun observeSpaces(): Flow<List<Space>> = channelFlow {
        auth.session.map { it?.id }.distinctUntilChanged().collectLatest { uid ->
            if (uid == null) {
                send(emptyList())
            } else {
                firestore.collection(SPACES).where { "memberIds" contains uid }.snapshots.collect { snapshot ->
                    send(snapshot.documents.mapNotNull(::toSpace))
                }
            }
        }
    }

    /**
     * The members of a space, live. A space made a moment ago is already in the list from the local write,
     * so its card can ask for the members before the server has the space, and the rules refuse that. The
     * listener asks again for a few seconds before it fails like any other read.
     */
    override fun observeMembers(spaceId: String): Flow<List<Member>> =
        firestore.collection(SPACES).document(spaceId).collection(MEMBERS).snapshots.map { snapshot ->
            snapshot.documents.map { it.toMember() }
        }.retryWhileRefused()

    /**
     * The space and its owner's membership go in one batch, so the member ids and the members
     * subcollection cannot drift. The id is made on the device, so this works offline ([writeLocally]).
     */
    override suspend fun createSpace(name: String, accent: Int, currency: String): String {
        val user = auth.requireUser()
        val space = firestore.collection(SPACES).document
        val batch = firestore.batch()
        batch.set(space, spaceDocument(name, accent, currency, user.id))
        batch.set(space.collection(MEMBERS).document(user.id), ownerMemberDocument(user.displayName, user.photoUrl))
        writeLocally("Space ${space.id}") { batch.commit() }
        return space.id
    }

    /** Writes only the role, so a change never overwrites the profile copy next to it. The rules decide who may. */
    override suspend fun changeRole(spaceId: String, userId: String, role: Role) {
        require(role != Role.OWNER) { "Ownership moves only through a transfer" }
        val member = firestore.collection(SPACES).document(spaceId).collection(MEMBERS).document(userId)
        writeLocally("Role of $userId in space $spaceId") { member.updateFields { "role" to roleValue(role) } }
    }

    /** Writes only the two days, on the caller's own member document: the rules let a member change nothing else. */
    override suspend fun setAway(spaceId: String, from: LocalDate, until: LocalDate) {
        require(isValidAway(from, until)) { "An away period ends on or after the day it starts" }
        val user = auth.requireUser()
        val member = firestore.collection(SPACES).document(spaceId).collection(MEMBERS).document(user.id)
        writeLocally("Away period of ${user.id} in space $spaceId") {
            member.updateFields {
                "awayFrom" to from.toString()
                "awayUntil" to until.toString()
            }
        }
    }

    override suspend fun clearAway(spaceId: String) {
        val user = auth.requireUser()
        val member = firestore.collection(SPACES).document(spaceId).collection(MEMBERS).document(user.id)
        writeLocally("Clearing the away period of ${user.id} in space $spaceId") {
            member.updateFields {
                "awayFrom" to FieldValue.delete
                "awayUntil" to FieldValue.delete
            }
        }
    }

    /** Writes only the one switch, on the caller's own member document: the rules let a member change nothing else. */
    override suspend fun setNotification(spaceId: String, kind: NotificationKind, enabled: Boolean) {
        val user = auth.requireUser()
        val member = firestore.collection(SPACES).document(spaceId).collection(MEMBERS).document(user.id)
        writeLocally("Notifications of ${user.id} in space $spaceId") {
            member.updateFields { notificationField(kind) to enabled }
        }
    }

    /**
     * The batch is the one the rules accept for a join (ADR 0002): the caller added to `memberIds` and their
     * member document naming the invitation. The invitation is read from the server, so one revoked a moment ago
     * is not trusted from the cache, and the write is awaited: joining needs the server's answer, so it cannot
     * queue offline and surprise the user later.
     */
    override suspend fun joinSpace(code: String): String {
        val user = auth.requireUser()
        val document = firestore.collection(INVITATIONS).document(code).get(Source.SERVER)
        val invitation = mapInvitation(
            code = code,
            spaceId = document.field("spaceId"),
            createdBy = document.field("createdBy"),
            createdAt = document.instant("createdAt"),
            expiresAt = document.instant("expiresAt"),
            revoked = document.field("revoked"),
        )
        if (!document.exists || invitation == null) throw JoinException(JoinError.INVALID)
        if (invitation.revoked) throw JoinException(JoinError.REVOKED)
        if (!invitation.isActive(Clock.System.now())) throw JoinException(JoinError.EXPIRED)
        val mine = firestore.collection(SPACES).where { "memberIds" contains user.id }.get().documents
        if (mine.any { it.id == invitation.spaceId }) throw JoinException(JoinError.ALREADY_MEMBER)

        val space = firestore.collection(SPACES).document(invitation.spaceId)
        val batch = firestore.batch()
        batch.updateFields(space) { "memberIds" to FieldValue.arrayUnion(user.id) }
        val membership = joiningMemberDocument(user.displayName, user.photoUrl, code)
        batch.set(space.collection(MEMBERS).document(user.id), membership)
        writeOnServer("Joining space ${invitation.spaceId}") { batch.commit() }
        return invitation.spaceId
    }

    /** Writes only the name. The rules decide who may. */
    override suspend fun renameSpace(spaceId: String, name: String) {
        require(name.isNotBlank()) { "A space needs a name" }
        val space = firestore.collection(SPACES).document(spaceId)
        writeLocally("Renaming space $spaceId") { space.updateFields { "name" to name } }
    }

    /** Writes only the currency: the amounts stay as they are. The rules keep its decimals. */
    override suspend fun changeCurrency(spaceId: String, currency: String) {
        val space = firestore.collection(SPACES).document(spaceId)
        writeLocally("Currency of space $spaceId") { space.updateFields { "currency" to currency } }
    }

    /** Writes all three switches, so the space no longer depends on the defaults. */
    override suspend fun setPermissions(spaceId: String, permissions: Permissions) {
        val space = firestore.collection(SPACES).document(spaceId)
        writeLocally("Permissions of space $spaceId") {
            space.updateFields {
                FieldPath(PERMISSIONS, PERMISSION_PLAN) to permissions.plan
                FieldPath(PERMISSIONS, PERMISSION_EXPENSES) to permissions.expenses
                FieldPath(PERMISSIONS, PERMISSION_INVITE) to permissions.invite
            }
        }
    }

    /**
     * One batch takes the user out of `memberIds` and deletes their member document, so the two cannot drift. The
     * rules refuse the owner, so nothing else checks it.
     */
    override suspend fun leaveSpace(spaceId: String) {
        val user = auth.requireUser()
        val space = firestore.collection(SPACES).document(spaceId)
        val batch = firestore.batch()
        batch.updateFields(space) {
            "memberIds" to FieldValue.arrayRemove(user.id)
            FieldPath("formerMembers", user.id) to user.displayName
        }
        batch.delete(space.collection(MEMBERS).document(user.id))
        writeLocally("Leaving space $spaceId") { batch.commit() }
    }

    /**
     * One batch takes the member out of `memberIds` and deletes their member document, so the two cannot drift.
     * The rules decide who may remove whom, so nothing else checks it.
     */
    override suspend fun removeMember(spaceId: String, userId: String, displayName: String) {
        require(userId != auth.requireUser().id) { "Leaving a space is not removing someone from it" }
        val space = firestore.collection(SPACES).document(spaceId)
        val batch = firestore.batch()
        batch.updateFields(space) {
            "memberIds" to FieldValue.arrayRemove(userId)
            FieldPath("formerMembers", userId) to displayName
        }
        batch.delete(space.collection(MEMBERS).document(userId))
        writeLocally("Removing $userId from space $spaceId") { batch.commit() }
    }

    /**
     * Deletes the space document only. Its members and items stay behind, unreadable: the rules let only members
     * of an existing space read them (ADR 0004). The rules decide who may.
     */
    override suspend fun deleteSpace(spaceId: String) {
        // ponytail: orphaned subcollections stay in storage; a Cloud Function on delete can clear them.
        val space = firestore.collection(SPACES).document(spaceId)
        writeLocally("Deleting space $spaceId") { space.delete() }
    }

    /** The batch the rules accept for a transfer (ADR 0004): `ownerId`, the new owner's role and the caller's. */
    override suspend fun transferOwnership(spaceId: String, userId: String) {
        val user = auth.requireUser()
        require(userId != user.id) { "The owner already owns the space" }
        val space = firestore.collection(SPACES).document(spaceId)
        val batch = firestore.batch()
        batch.updateFields(space) { "ownerId" to userId }
        batch.updateFields(space.collection(MEMBERS).document(userId)) { "role" to roleValue(Role.OWNER) }
        batch.updateFields(space.collection(MEMBERS).document(user.id)) { "role" to roleValue(Role.ADMIN) }
        writeLocally("Ownership of space $spaceId") { batch.commit() }
    }

    override suspend fun setArchived(spaceId: String, archived: Boolean) {
        val space = firestore.collection(SPACES).document(spaceId)
        writeLocally("Changing archive status of space $spaceId") { space.updateFields { "archived" to archived } }
    }

    private fun toSpace(document: DocumentSnapshot): Space? =
        mapSpace(
            document.id,
            StoredSpace(
                name = document.field("name"),
                accent = document.field("accent"),
                memberIds = document.field("memberIds"),
                formerMembers = document.field("formerMembers"),
                currency = document.field("currency"),
                permissions = document.field(PERMISSIONS),
                archived = document.field("archived"),
            ),
        ).also {
            if (it == null) Logger.w { "Skipping the malformed space ${document.id}" }
        }
}
