package com.orbit.app.feature.spacehome

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.orbit.app.core.designsystem.component.*
import com.orbit.app.domain.usecase.ItemKindFilter
import com.orbit.app.domain.usecase.ItemMemberFilter
import com.orbit.app.feature.item.ui.face
import orbit.shared.generated.resources.*
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** Every filter of a list in one sheet: whose things, which kind, or one person's. */
@Composable
internal fun SpaceItemFilterSheet(
    state: ItemFiltersUiState,
    onMember: (ItemMemberFilter) -> Unit,
    onKind: (ItemKindFilter) -> Unit,
    onDismiss: () -> Unit,
) {
    if (!state.open) return
    OrbitSheet(
        title = stringResource(Res.string.items_filters),
        closeDescription = stringResource(Res.string.close),
        onDismiss = onDismiss,
        confirmText = stringResource(Res.string.items_filters_done),
        onConfirm = onDismiss,
    ) {
        OrbitFilterGroup(
            stringResource(Res.string.items_filter_person),
            listOf(
                OrbitFilterOption(stringResource(Res.string.filter_all), state.selection.member == ItemMemberFilter.All),
                OrbitFilterOption(stringResource(Res.string.filter_mine), state.selection.member == ItemMemberFilter.Mine),
            ),
            { onMember(if (it == 0) ItemMemberFilter.All else ItemMemberFilter.Mine) },
        )
        OrbitFilterGroup(
            stringResource(Res.string.items_filter_kind),
            ItemKindFilter.entries.map { OrbitFilterOption(stringResource(it.label), state.selection.kind == it) },
            { onKind(ItemKindFilter.entries[it]) },
        )
        OrbitSectionHeader(stringResource(Res.string.items_filter_member), Modifier.fillMaxWidth())
        OrbitGroup(state.members, key = { it.id }, Modifier.fillMaxWidth()) { person ->
            OrbitMemberRow(
                person.face(), person.id == state.selectedMemberId,
                { onMember(ItemMemberFilter.Member(person.id)) }, Modifier.fillMaxWidth()
            )
        }
    }
}

internal val ItemKindFilter.label: StringResource
    get() = when (this) {
        ItemKindFilter.ALL -> Res.string.items_filter_all_kinds
        ItemKindFilter.LISTS -> Res.string.filter_lists
        ItemKindFilter.CHORES -> Res.string.filter_chores
        ItemKindFilter.BILLS -> Res.string.filter_bills
    }
