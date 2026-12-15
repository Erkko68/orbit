package com.orbit.app.feature.spacehome

import com.orbit.app.domain.model.Member
import com.orbit.app.domain.usecase.DateRange
import com.orbit.app.domain.usecase.ItemFilters
import com.orbit.app.domain.usecase.ItemKindFilter
import com.orbit.app.domain.usecase.MemberFilter
import com.orbit.app.feature.item.ItemFace
import com.orbit.app.feature.item.faces

/** Each tab owns its choices and sheet; member reads only supply names and faces. */
data class ItemFiltersUiState(
    val selection: ItemFilters = ItemFilters(),
    val members: List<ItemFace> = emptyList(),
    /** The filter sheet is open. */
    val open: Boolean = false,
) {
    val activeCount: Int
        get() = (if (selection.member == MemberFilter.All) 0 else 1) +
                (if (selection.kind == ItemKindFilter.ALL) 0 else 1) +
                (if (selection.range == DateRange.ANY) 0 else 1)

    val selectedMemberId: String? get() = (selection.member as? MemberFilter.Member)?.id

    internal fun selectMember(member: MemberFilter) = select(selection.copy(member = member))

    internal fun selectKind(kind: ItemKindFilter) = select(selection.copy(kind = kind))

    internal fun selectRange(range: DateRange) = select(selection.copy(range = range))

    private fun select(selection: ItemFilters) = copy(selection = selection)
}

internal fun List<Member>.filterFaces(): List<ItemFace> = faces().sortedWith(compareBy({ it.name }, { it.id }))
