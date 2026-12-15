package com.orbit.app.domain.usecase

import com.orbit.app.domain.model.Assignment
import com.orbit.app.domain.model.Item
import kotlinx.datetime.LocalDate

/** Person, kind and time combine; they only select rows and never change an item. */
data class ItemFilters(
    val member: MemberFilter = MemberFilter.All,
    val kind: ItemKindFilter = ItemKindFilter.ALL,
    val range: DateRange = DateRange.ANY,
) {
    fun matches(item: Item, userId: String?, today: LocalDate): Boolean {
        val personMatches = when (val person = member) {
            MemberFilter.All -> true
            MemberFilter.Mine -> userId != null && item.modules.isAssignedTo(userId)
            is MemberFilter.Member -> item.modules.isAssignedTo(person.id)
        }
        val kindMatches = when (kind) {
            ItemKindFilter.ALL -> true
            ItemKindFilter.LISTS -> item.modules.hasEntries
            ItemKindFilter.CHORES -> item.modules.assignment is Assignment.Rotation
            ItemKindFilter.BILLS -> item.modules.cost != null
        }
        return personMatches && kindMatches && range.dueBy(item.modules.schedule?.deadline, today)
    }
}

/** Whose things a list shows: everyone's, the user's, or one member's. Items and expenses filter by it alike. */
sealed interface MemberFilter {
    data object All : MemberFilter
    data object Mine : MemberFilter
    data class Member(val id: String) : MemberFilter
}

enum class ItemKindFilter { ALL, LISTS, CHORES, BILLS }
