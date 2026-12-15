package com.orbit.app.feature.member

import com.orbit.app.domain.model.Role
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.StringResource

/** The members of a space, and the role change or handover the owner is making. */
data class SpaceMembersUiState(
    val archived: Boolean = false,
    /** The space's name, for the member screen's header and the handover dialog. */
    val spaceName: String = "",
    /** The members have not arrived yet. */
    val loading: Boolean = false,
    /** Loading the members failed. Cleared by a retry. */
    val loadFailed: Boolean = false,
    val members: List<SpaceMember> = emptyList(),
    /** The member whose role is changing, or failed to change last. */
    val changing: String? = null,
    /** A role change or a transfer is under way. */
    val busy: Boolean = false,
    /** The last of those failed. Cleared by the next attempt. */
    val failed: Boolean = false,
    /** The member whose role the sheet is picking, while it is open. */
    val pickingRole: SpaceMember? = null,
    /** The member the user is about to take out of the space, while the dialog asks (#264). */
    val removing: SpaceMember? = null,
    /** The admin the user is about to hand the space to, while the dialog asks. */
    val transferTo: SpaceMember? = null,
    /** The user ticked that only the new owner can give the space back. */
    val transferAcknowledged: Boolean = false,
    /** The member the user just removed, until their screen has gone back. */
    val removedMemberId: String? = null,
) {
    val hasNoOtherMembers: Boolean get() = !loading && !loadFailed && members.none { !it.isYou }

    val canTransfer: Boolean get() = transferTo != null && transferAcknowledged && !busy

    /** Changing the role of [memberId] failed, which their screen says. */
    fun roleFailed(memberId: String): Boolean = failed && changing == memberId

    /** The members under their role, the owner first. Within a role the user comes first, then by name. */
    val sortedByRole: List<SpaceMember>
        get() = members.sortedWith(
            compareBy<SpaceMember> { it.currentRole }.thenByDescending { it.isYou }.thenBy { it.name.lowercase() },
        )

    /** The sheet or a dialog of a role change is open, and says a failure itself. */
    private val dialogOpen: Boolean get() = pickingRole != null || removing != null || transferTo != null

    /** Changing the role of [memberId] failed with no sheet or dialog open to say so, so their screen does. */
    fun roleFailedOnScreen(memberId: String): Boolean = roleFailed(memberId) && !dialogOpen
}

data class SpaceMember(
    val id: String,
    /** Their place in the space, which keeps their colour and shape wherever they are listed. */
    val index: Int,
    val name: String,
    val initials: String,
    val photoUrl: String?,
    val role: StringResource,
    val currentRole: Role,
    /** The signed-in user: their chip says "You". */
    val isYou: Boolean = false,
    /** The user owns the space and this is someone else: they make a member admin, or an admin member. */
    val canChangeRole: Boolean = false,
    /** The user owns the space and this is an admin, to whom they can hand it. */
    val canTakeOwnership: Boolean = false,
    /** The user may take this member out of the space: the owner anyone else, an admin a plain member (#264). */
    val canRemove: Boolean = false,
    /** The last day of their away period while it runs or is ahead: "Away until 3 Nov" (#48). */
    val awayUntil: LocalDate? = null,
)
