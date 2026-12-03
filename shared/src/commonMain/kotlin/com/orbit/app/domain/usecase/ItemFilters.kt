package com.orbit.app.domain.usecase

import com.orbit.app.domain.model.Assignment
import com.orbit.app.domain.model.Item

/** Person and kind combine; they only select rows and never change an item. */
data class ItemFilters(
    val member: ItemMemberFilter = ItemMemberFilter.All,
    val kind: ItemKindFilter = ItemKindFilter.ALL,
) {
    fun matches(item: Item, userId: String?): Boolean {
        val personMatches = when (val person = member) {
            ItemMemberFilter.All -> true
            ItemMemberFilter.Mine -> userId != null && item.modules.isAssignedTo(userId)
            is ItemMemberFilter.Member -> item.modules.isAssignedTo(person.id)
        }
        val kindMatches = when (kind) {
            ItemKindFilter.ALL -> true
            ItemKindFilter.LISTS -> item.modules.hasEntries
            ItemKindFilter.CHORES -> item.modules.assignment is Assignment.Rotation
            ItemKindFilter.BILLS -> item.modules.cost != null
        }
        return personMatches && kindMatches
    }
}

sealed interface ItemMemberFilter {
    data object All : ItemMemberFilter
    data object Mine : ItemMemberFilter
    data class Member(val id: String) : ItemMemberFilter
}

enum class ItemKindFilter { ALL, LISTS, CHORES, BILLS }
