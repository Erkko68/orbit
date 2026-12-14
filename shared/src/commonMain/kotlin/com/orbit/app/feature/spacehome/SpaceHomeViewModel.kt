package com.orbit.app.feature.spacehome

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.orbit.app.core.decorating
import com.orbit.app.core.initialsOf
import com.orbit.app.core.network.Connectivity
import com.orbit.app.core.orOnFailure
import com.orbit.app.core.receipt.ReceiptTextRecognizer
import com.orbit.app.domain.model.Permissions
import com.orbit.app.domain.model.roleOf
import com.orbit.app.domain.repository.AuthRepository
import com.orbit.app.domain.repository.LastSpaceRepository
import com.orbit.app.domain.repository.SpaceRepository
import com.orbit.app.feature.item.faces
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

class SpaceHomeViewModel(
    private val spaceId: String,
    spaces: SpaceRepository,
    lastSpace: LastSpaceRepository,
    auth: AuthRepository,
    connectivity: Connectivity,
    receipts: ReceiptTextRecognizer,
) : ViewModel() {
    /** The destination. The rest stays empty: [uiState] fills it from the repositories. */
    private val form = MutableStateFlow(SpaceHomeUiState(scanAvailable = receipts.isAvailable()))

    init {
        // The app opens into the space opened last.
        lastSpace.remember(spaceId)
    }

    val uiState: StateFlow<SpaceHomeUiState> = combine(
        spaces.observeSpaces().decorating("Loading the spaces", emptyList()),
        spaces.observeMembers(spaceId).decorating("Loading the members of $spaceId", emptyList()),
        auth.session,
        combine(form, connectivity.isOnline().orOnFailure("Observing the connection", true)) { state, online ->
            state.copy(online = online)
        },
    ) { allSpaces, members, user, form ->
        val space = allSpaces.firstOrNull { it.id == spaceId }
        val role = members.roleOf(user?.id)
        form.copy(
            name = space?.name.orEmpty(),
            userInitials = initialsOf(user?.displayName.orEmpty()),
            userPhotoUrl = user?.photoUrl,
            assistantEnabled = user?.assistantEnabled != false,
            faces = members.faces(),
            may = (space?.permissions ?: Permissions()).forRole(role),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SpaceHomeUiState())

    fun selectTab(tab: SpaceHomeTab) = form.update { it.copy(tab = tab) }

    fun openTidyUp() = form.update { it.copy(tidyUpOpen = true) }

    fun closeTidyUp() = form.update { it.copy(tidyUpOpen = false) }
}
