package com.orbit.app.feature.spacehome

import com.orbit.app.domain.model.Member
import com.orbit.app.domain.usecase.ItemFilters
import com.orbit.app.domain.usecase.ItemMemberFilter
import com.orbit.app.domain.usecase.ItemKindFilter
import com.orbit.app.feature.item.ItemFace

/** Each tab owns its choices and sheet; member reads only supply names and faces. */
data class ItemFiltersUiState(
    val selection: ItemFilters = ItemFilters(),
    val members: List<ItemFace> = emptyList(),
    /** The filter sheet is open. */
    val open: Boolean = false,
) {
    val activeCount: Int
        get() = (if (selection.member == ItemMemberFilter.All) 0 else 1) +
                (if (selection.kind == ItemKindFilter.ALL) 0 else 1)

    /** The filters only the sheet shows, for a list whose switch already says Mine or everyone's. */
    val sheetCount: Int
        get() = (if (selection.member is ItemMemberFilter.Member) 1 else 0) +
                (if (selection.kind == ItemKindFilter.ALL) 0 else 1)
    val selectedMemberId: String? get() = (selection.member as? ItemMemberFilter.Member)?.id
    val selectedMemberName: String?
        get() = selectedMemberId?.let { id ->
            members.firstOrNull { it.id == id }?.name ?: id
        }

    internal fun selectMember(member: ItemMemberFilter) = select(selection.copy(member = member))

    internal fun selectKind(kind: ItemKindFilter) = select(selection.copy(kind = kind))

    private fun select(selection: ItemFilters) = copy(selection = selection)
}

internal fun List<Member>.filterFaces(): List<ItemFace> = mapIndexed { index, member ->
    ItemFace(member.userId, member.displayName, index, member.photoUrl)
}.sortedWith(compareBy({ it.name }, { it.id }))
