package com.orbit.app.feature.spacehome

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.orbit.app.core.designsystem.component.*
import com.orbit.app.domain.usecase.ItemKindFilter
import com.orbit.app.domain.usecase.ItemMemberFilter
import com.orbit.app.feature.item.ui.face
import orbit.shared.generated.resources.*
import org.jetbrains.compose.resources.stringResource

/** One sheet: Calendar offers both groups, Tasks opens the chosen group. */
@Composable
internal fun SpaceItemFilterSheet(
    state: ItemFiltersUiState,
    onMember: (ItemMemberFilter) -> Unit,
    onKind: (ItemKindFilter) -> Unit,
    onDismiss: () -> Unit,
) {
    val picker = state.picker ?: return
    OrbitSheet(
        title = stringResource(
            when (picker) {
                ItemFilterPicker.PERSON -> Res.string.items_filter_person
                ItemFilterPicker.KIND -> Res.string.items_filter_kind
                ItemFilterPicker.ALL -> Res.string.items_filters
            }
        ),
        closeDescription = stringResource(Res.string.close),
        onDismiss = onDismiss,
        confirmText = if (picker == ItemFilterPicker.ALL) stringResource(Res.string.items_filters_done) else null,
        onConfirm = onDismiss,
    ) {
        if (picker != ItemFilterPicker.KIND) {
            OrbitFilterGroup(
                stringResource(Res.string.items_filter_person),
                listOf(
                    OrbitFilterOption(
                        stringResource(Res.string.filter_all),
                        state.selection.member == ItemMemberFilter.All
                    ),
                    OrbitFilterOption(
                        stringResource(Res.string.filter_mine),
                        state.selection.member == ItemMemberFilter.Mine
                    ),
                ),
                { onMember(if (it == 0) ItemMemberFilter.All else ItemMemberFilter.Mine) },
            )
        }
        if (picker != ItemFilterPicker.PERSON) {
            OrbitFilterGroup(
                stringResource(Res.string.items_filter_kind),
                ItemKindFilter.entries.map { OrbitFilterOption(stringResource(it.label), state.selection.kind == it) },
                { onKind(ItemKindFilter.entries[it]) },
            )
        }
        if (picker != ItemFilterPicker.KIND) {
            OrbitSectionHeader(stringResource(Res.string.items_filter_member), Modifier.fillMaxWidth())
            OrbitGroup(state.members, key = { it.id }, Modifier.fillMaxWidth()) { person ->
                OrbitMemberRow(
                    person.face(), person.id == state.selectedMemberId,
                    { onMember(ItemMemberFilter.Member(person.id)) }, Modifier.fillMaxWidth()
                )
            }
        }
    }
}
