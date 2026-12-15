package com.orbit.app.testing

import com.orbit.app.data.repository.requireUser
import com.orbit.app.domain.model.JoinError
import com.orbit.app.domain.model.JoinException
import com.orbit.app.domain.model.Member
import com.orbit.app.domain.model.NotificationKind
import com.orbit.app.domain.model.Permissions
import com.orbit.app.domain.model.Role
import com.orbit.app.domain.model.currenciesLike
import com.orbit.app.domain.model.isValidAway
import com.orbit.app.domain.model.Space
import com.orbit.app.domain.repository.AuthRepository
import com.orbit.app.domain.repository.SpaceRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.datetime.LocalDate
import kotlin.time.Clock

/**
 * Spaces and members in memory. A new space only member is its owner. Joining looks the code up in
 * [invitations], so a test that joins gives it the invitations it created.
 */
class InMemorySpaceRepository(
    private val auth: AuthRepository,
    private val invitations: InMemoryInvitationRepository? = null,
    private val clock: Clock = Clock.System,
) : SpaceRepository {
    private val spaces = MutableStateFlow(emptyList<Space>())
    private val members = MutableStateFlow(emptyMap<String, List<Member>>())

    override fun observeSpaces(): Flow<List<Space>> = combine(auth.session, spaces) { user, all ->
        all.filter { user != null && user.id in it.memberIds }
    }

    override fun observeMembers(spaceId: String): Flow<List<Member>> =
        members.map { it[spaceId].orEmpty() }

    override suspend fun createSpace(name: String, accent: Int, currency: String): String {
        val user = auth.requireUser()
        val before = spaces.getAndUpdate {
            it + Space("space-${it.size + 1}", name, accent, listOf(user.id), currency = currency)
        }
        val id = "space-${before.size + 1}"
        members.update { it + (id to listOf(Member(user.id, user.displayName, user.photoUrl, Role.OWNER))) }
        return id
    }

    override suspend fun changeRole(spaceId: String, userId: String, role: Role) {
        require(role != Role.OWNER) { "Ownership moves only through a transfer" }
        val actorId = auth.requireUser().id
        val team = members.value[spaceId].orEmpty()
        check(team.firstOrNull { it.userId == actorId }?.role?.managesSpace == true) {
            "Only an owner or admin can change a role"
        }
        val target = checkNotNull(team.firstOrNull { it.userId == userId }) { "Not a member of the space" }
        check(target.role != Role.OWNER) { "The role of the owner cannot change" }
        members.update { all ->
            all + (spaceId to team.map { if (it.userId == userId) it.copy(role = role) else it })
        }
    }

    override suspend fun setAway(spaceId: String, from: LocalDate, until: LocalDate) {
        require(isValidAway(from, until)) { "An away period ends on or after the day it starts" }
        updateMe(spaceId) { it.copy(awayFrom = from, awayUntil = until) }
    }

    override suspend fun clearAway(spaceId: String) = updateMe(spaceId) { it.copy(awayFrom = null, awayUntil = null) }

    override suspend fun setNotification(spaceId: String, kind: NotificationKind, enabled: Boolean) =
        updateMe(spaceId) {
            if (kind == NotificationKind.CHANGES) it.copy(notifyChanges = enabled) else it.copy(notifyAssignments = enabled)
        }

    private suspend fun updateMe(spaceId: String, change: (Member) -> Member) {
        val userId = auth.requireUser().id
        val team = members.value[spaceId].orEmpty()
        check(team.any { it.userId == userId }) { "Not a member of the space" }
        members.update { all -> all + (spaceId to team.map { if (it.userId == userId) change(it) else it }) }
    }

    override suspend fun renameSpace(spaceId: String, name: String) {
        require(name.isNotBlank()) { "A space needs a name" }
        editSpace(spaceId) { it.copy(name = name) }
    }

    override suspend fun changeCurrency(spaceId: String, currency: String) = editSpace(spaceId) {
        check(currency in currenciesLike(it.currency)) { "Amounts are not converted" }
        it.copy(currency = currency)
    }

    override suspend fun setPermissions(spaceId: String, permissions: Permissions) =
        editSpace(spaceId) { it.copy(permissions = permissions) }

    override suspend fun setArchived(spaceId: String, archived: Boolean) {
        val actorId = auth.requireUser().id
        check(members.value[spaceId].orEmpty().any { it.userId == actorId && it.role == Role.OWNER })
        editSpace(spaceId) { it.copy(archived = archived) }
    }

    private suspend fun editSpace(spaceId: String, change: (Space) -> Space) {
        val actorId = auth.requireUser().id
        check(members.value[spaceId].orEmpty().firstOrNull { it.userId == actorId }?.role?.managesSpace == true) {
            "Only an owner or admin can edit a space"
        }
        spaces.update { all ->
            all.map { if (it.id == spaceId) change(it) else it }
        }
    }

    override suspend fun leaveSpace(spaceId: String) {
        val userId = auth.requireUser().id
        val team = members.value[spaceId].orEmpty()
        val me = checkNotNull(team.firstOrNull { it.userId == userId }) { "Not a member of the space" }
        check(me.role != Role.OWNER) { "The owner deletes the space or hands it over" }
        spaces.update { all ->
            all.map {
                if (it.id != spaceId) return@map it
                it.copy(memberIds = it.memberIds - userId, formerMembers = it.formerMembers + (userId to me.displayName))
            }
        }
        members.update { all -> all + (spaceId to team - me) }
    }

    override suspend fun removeMember(spaceId: String, userId: String, displayName: String) {
        val actorId = auth.requireUser().id
        val team = members.value[spaceId].orEmpty()
        val actor = checkNotNull(team.firstOrNull { it.userId == actorId }) { "Not a member of the space" }
        check(userId != actorId) { "Leaving a space is not removing someone from it" }
        val target = checkNotNull(team.firstOrNull { it.userId == userId }) { "Not a member of the space" }
        check(target.role != Role.OWNER) { "The owner is never removed" }
        check(actor.role == Role.OWNER || target.role == Role.MEMBER) { "An admin removes only a plain member" }
        check(actor.role.managesSpace) { "Only an owner or admin can remove a member" }
        spaces.update { all ->
            all.map {
                if (it.id != spaceId) return@map it
                it.copy(memberIds = it.memberIds - userId, formerMembers = it.formerMembers + (userId to displayName))
            }
        }
        members.update { all -> all + (spaceId to team - target) }
    }

    override suspend fun deleteSpace(spaceId: String) {
        val userId = auth.requireUser().id
        check(members.value[spaceId].orEmpty().firstOrNull { it.userId == userId }?.role == Role.OWNER) {
            "Only the owner can delete the space"
        }
        spaces.update { all -> all.filterNot { it.id == spaceId } }
        members.update { it - spaceId }
    }

    override suspend fun transferOwnership(spaceId: String, userId: String) {
        val actorId = auth.requireUser().id
        val team = members.value[spaceId].orEmpty()
        check(team.firstOrNull { it.userId == actorId }?.role == Role.OWNER) { "Only the owner can hand it over" }
        check(userId != actorId && team.any { it.userId == userId }) { "Not another member of the space" }
        val roles = mapOf(userId to Role.OWNER, actorId to Role.ADMIN)
        members.update { all -> all + (spaceId to team.map { it.copy(role = roles[it.userId] ?: it.role) }) }
    }

    /** Gives a space a member without an invitation, so tests can have more than the owner in it. */
    fun addMember(spaceId: String, member: Member) {
        spaces.update { all ->
            all.map { if (it.id == spaceId) it.copy(memberIds = it.memberIds + member.userId) else it }
        }
        members.update { all -> all + (spaceId to all[spaceId].orEmpty() + member) }
    }

    override suspend fun joinSpace(code: String): String {
        val user = auth.requireUser()
        val invitation = invitations?.find(code) ?: throw JoinException(JoinError.INVALID)
        if (invitation.revoked) throw JoinException(JoinError.REVOKED)
        if (!invitation.isActive(clock.now())) throw JoinException(JoinError.EXPIRED)
        val space = spaces.value.firstOrNull { it.id == invitation.spaceId } ?: throw JoinException(JoinError.INVALID)
        if (user.id in space.memberIds) throw JoinException(JoinError.ALREADY_MEMBER)
        addMember(space.id, Member(user.id, user.displayName, user.photoUrl, Role.MEMBER))
        return space.id
    }
}
