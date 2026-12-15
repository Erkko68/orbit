package com.orbit.app.feature.spacehome

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.orbit.app.core.designsystem.component.*
import com.orbit.app.domain.usecase.DateRange
import com.orbit.app.domain.usecase.ItemKindFilter
import com.orbit.app.domain.usecase.MemberFilter
import com.orbit.app.feature.item.ui.face
import orbit.shared.generated.resources.*
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** Every filter of a list in one sheet: whose things, which kind, by when, or one person's. */
@Composable
internal fun SpaceItemFilterSheet(
    state: ItemFiltersUiState,
    onMember: (MemberFilter) -> Unit,
    onKind: (ItemKindFilter) -> Unit,
    onRange: (DateRange) -> Unit,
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
                OrbitFilterOption(stringResource(Res.string.filter_all), state.selection.member == MemberFilter.All),
                OrbitFilterOption(stringResource(Res.string.filter_mine), state.selection.member == MemberFilter.Mine),
            ),
            { onMember(if (it == 0) MemberFilter.All else MemberFilter.Mine) },
        )
        OrbitFilterGroup(
            stringResource(Res.string.items_filter_kind),
            ItemKindFilter.entries.map { OrbitFilterOption(stringResource(it.label), state.selection.kind == it) },
            { onKind(ItemKindFilter.entries[it]) },
        )
        RangeFilter(state.selection.range, onRange)
        OrbitSectionHeader(stringResource(Res.string.items_filter_member), Modifier.fillMaxWidth())
        OrbitGroup(state.members, key = { it.id }, Modifier.fillMaxWidth()) { person ->
            OrbitMemberRow(
                person.face(), person.id == state.selectedMemberId,
                { onMember(MemberFilter.Member(person.id)) }, Modifier.fillMaxWidth()
            )
        }
    }
}

/** The time range of a list's filters, the same on Tasks and Expenses. */
@Composable
internal fun RangeFilter(selected: DateRange, onSelect: (DateRange) -> Unit) {
    OrbitFilterGroup(
        stringResource(Res.string.filter_when),
        DateRange.entries.map { OrbitFilterOption(stringResource(it.label), it == selected) },
        { onSelect(DateRange.entries[it]) },
    )
}

private val DateRange.label: StringResource
    get() = when (this) {
        DateRange.ANY -> Res.string.filter_any_time
        DateRange.TODAY -> Res.string.filter_today
        DateRange.WEEK -> Res.string.filter_this_week
        DateRange.MONTH -> Res.string.filter_this_month
    }

internal val ItemKindFilter.label: StringResource
    get() = when (this) {
        ItemKindFilter.ALL -> Res.string.items_filter_all_kinds
        ItemKindFilter.LISTS -> Res.string.filter_lists
        ItemKindFilter.CHORES -> Res.string.filter_chores
        ItemKindFilter.BILLS -> Res.string.filter_bills
    }
