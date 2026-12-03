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
    val picker: ItemFilterPicker? = null,
) {
    val activeCount: Int
        get() = (if (selection.member == ItemMemberFilter.All) 0 else 1) +
                (if (selection.kind == ItemKindFilter.ALL) 0 else 1)
    val hasPersonFilter: Boolean get() = selection.member != ItemMemberFilter.All
    val hasKindFilter: Boolean get() = selection.kind != ItemKindFilter.ALL
    val selectedMemberId: String? get() = (selection.member as? ItemMemberFilter.Member)?.id
    val selectedMemberName: String?
        get() = selectedMemberId?.let { id ->
            members.firstOrNull { it.id == id }?.name ?: id
        }

    internal fun selectMember(member: ItemMemberFilter) = select(selection.copy(member = member))

    internal fun selectKind(kind: ItemKindFilter) = select(selection.copy(kind = kind))

    private fun select(selection: ItemFilters) = copy(
        selection = selection,
        picker = picker.takeIf { it == ItemFilterPicker.ALL },
    )
}

enum class ItemFilterPicker { PERSON, KIND, ALL }

internal fun List<Member>.filterFaces(): List<ItemFace> = mapIndexed { index, member ->
    ItemFace(member.userId, member.displayName, index, member.photoUrl)
}.sortedWith(compareBy({ it.name }, { it.id }))
