package com.orbit.app.feature.space

import com.orbit.app.feature.assistant.assistantUnavailable
import org.jetbrains.compose.resources.StringResource

data class SpaceUiState(
    /** The spaces have not arrived yet. */
    val loading: Boolean = false,
    /** Loading the spaces failed. Cleared by a retry. */
    val loadFailed: Boolean = false,
    /** The signed-in user's initials, for the account avatar. */
    val userInitials: String = "",
    /** The signed-in user's photo, for the account avatar. */
    val userPhotoUrl: String? = null,
    /** The signed-in user's spaces. Each one is drawn by a space card, which loads it by id. */
    val spaceIds: List<String> = emptyList(),
    /** An invitation link was opened and its code waits for the new space screen, which offers joining it. */
    val invitationWaiting: Boolean = false,
    /** The phone has an internet connection, which the assistant needs (#63). */
    val online: Boolean = true,
    /** The assistant is turned on in the user's account (#112). */
    val assistantEnabled: Boolean = true,
) {
    /** Why the assistant's entry is disabled, or null when it opens. */
    val assistantUnavailable: StringResource? get() = assistantUnavailable(online, assistantEnabled)

    /** Offer setup only when an empty list has loaded successfully. */
    val showFirstRunChoice: Boolean get() = !loading && !loadFailed && spaceIds.isEmpty()
}
