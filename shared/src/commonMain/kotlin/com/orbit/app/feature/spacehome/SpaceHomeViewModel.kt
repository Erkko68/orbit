package com.orbit.app.feature.spacehome

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.orbit.app.core.decorating
import com.orbit.app.core.initialsOf
import com.orbit.app.core.network.Connectivity
import com.orbit.app.core.orOnFailure
import com.orbit.app.core.receipt.ReceiptTextRecognizer
import com.orbit.app.core.today
import com.orbit.app.domain.model.Item
import com.orbit.app.domain.model.Permissions
import com.orbit.app.domain.model.isDueFor
import com.orbit.app.domain.model.roleOf
import com.orbit.app.domain.repository.AuthRepository
import com.orbit.app.domain.repository.ItemRepository
import com.orbit.app.domain.repository.LastSpaceRepository
import com.orbit.app.domain.repository.SpaceRepository
import com.orbit.app.feature.item.faces
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.datetime.LocalDate

class SpaceHomeViewModel(
    private val spaceId: String,
    spaces: SpaceRepository,
    items: ItemRepository,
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

    /** The header only decorates: the items show their own failures, so here a failure says nothing rather than "all clear". */
    private val loadedItems: Flow<List<Item>?> = items.observeItems(spaceId)
        .map<List<Item>, List<Item>?> { it }
        .decorating("Loading the items of $spaceId", null)

    val uiState: StateFlow<SpaceHomeUiState> = combine(
        spaces.observeSpaces().decorating("Loading the spaces", emptyList()),
        spaces.observeMembers(spaceId).decorating("Loading the members of $spaceId", emptyList()),
        loadedItems,
        auth.session,
        combine(form, connectivity.isOnline().orOnFailure("Observing the connection", true)) { state, online ->
            state.copy(online = online)
        },
    ) { allSpaces, members, loaded, user, form ->
        val space = allSpaces.firstOrNull { it.id == spaceId }
        val role = members.roleOf(user?.id)
        val today = today()
        form.copy(
            name = space?.name.orEmpty(),
            userInitials = initialsOf(user?.displayName.orEmpty()),
            userPhotoUrl = user?.photoUrl,
            assistantEnabled = user?.assistantEnabled != false,
            faces = members.faces(),
            today = today,
            headline = loaded?.let { headlineOf(it, user?.id, today) },
            may = (space?.permissions ?: Permissions()).forRole(role),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SpaceHomeUiState())

    fun selectTab(tab: SpaceHomeTab) = form.update { it.copy(tab = tab) }

    /** Quick add, with the way to the assistant, opens from the add button's small button (#93). */
    fun openQuickAdd() = form.update { it.copy(quickAddOpen = true) }

    fun closeQuickAdd() = form.update { it.copy(quickAddOpen = false) }

    /** Tidy up takes quick add's place (#96). */
    fun openTidyUp() = form.update { it.copy(quickAddOpen = false, tidyUpOpen = true) }

    fun closeTidyUp() = form.update { it.copy(tidyUpOpen = false) }

    /** Calendar's month picked [day], or no day in the list: where a new item starts (#332). */
    fun pickDay(day: LocalDate?) = form.update { it.copy(pickedDay = day) }
}

private fun headlineOf(items: List<Item>, userId: String?, today: LocalDate): SpaceHeadline {
    val due = items.count { userId != null && it.isDueFor(userId, today) }
    return when {
        items.isEmpty() -> SpaceHeadline.Empty
        due == 0 -> SpaceHeadline.AllClear
        else -> SpaceHeadline.Due(due)
    }
}
