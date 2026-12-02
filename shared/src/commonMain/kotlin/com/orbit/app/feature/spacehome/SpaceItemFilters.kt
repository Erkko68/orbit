package com.orbit.app.feature.spacehome

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.orbit.app.core.designsystem.component.OrbitFilterChip
import com.orbit.app.core.designsystem.theme.OrbitSpacing
import com.orbit.app.domain.usecase.ItemKindFilter
import com.orbit.app.domain.usecase.ItemMemberFilter
import orbit.shared.generated.resources.*
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** Tasks keeps two labelled filter summaries; all choices live in their sheets. */
@Composable
internal fun SpaceItemFilters(
    state: ItemFiltersUiState,
    onOpenMember: () -> Unit,
    onOpenKind: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(OrbitSpacing.xs)) {
        OrbitFilterChip(
            stringResource(Res.string.items_filter_person_value, state.personLabel()),
            state.hasPersonFilter, onOpenMember, icon = Res.drawable.ic_tune,
        )
        OrbitFilterChip(
            stringResource(
                Res.string.items_filter_kind_value,
                stringResource(if (state.hasKindFilter) state.selection.kind.label else Res.string.filter_all)
            ),
            state.hasKindFilter, onOpenKind, icon = Res.drawable.ic_tune,
        )
    }
}

@Composable
internal fun ItemFiltersUiState.personLabel(): String = when (selection.member) {
    ItemMemberFilter.All -> stringResource(Res.string.filter_all)
    ItemMemberFilter.Mine -> stringResource(Res.string.filter_mine)
    is ItemMemberFilter.Member -> selectedMemberName.orEmpty()
}

internal val ItemKindFilter.label: StringResource
    get() = when (this) {
        ItemKindFilter.ALL -> Res.string.items_filter_all_kinds
        ItemKindFilter.LISTS -> Res.string.filter_lists
        ItemKindFilter.CHORES -> Res.string.filter_chores
        ItemKindFilter.BILLS -> Res.string.filter_bills
    }