package com.orbit.app.feature.expense

import com.orbit.app.domain.usecase.ExpenseSplit
import com.orbit.app.core.MoneyLocale
import com.orbit.app.feature.expense.split.SharesDraft
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ExpenseSplitProgressTest {
    private val state = ExpenseUiState(
        amount = "12,40",
        locale = MoneyLocale(",", "."),
        sharesDraft = SharesDraft(
            mode = ExpenseSplit.EXACT,
            selected = setOf("ana", "bea"),
            exact = mapOf("ana" to "7,00", "bea" to "3,00"),
        ),
    )

    private fun ExpenseUiState.withShares(change: SharesDraft.() -> SharesDraft) = copy(sharesDraft = sharesDraft.change())

    @Test
    fun reportsTheAmountStillToAssignAndTheExcessAndAnExactMatch() {
        val short = requireNotNull(state.splitProgress)
        assertEquals(1000L, short.assigned)
        assertEquals(240L, short.remaining)
        assertNull(short.excess)
        assertFalse(short.matched)
        val over = requireNotNull(state.withShares { copy(exact = mapOf("ana" to "7,00", "bea" to "6,00")) }.splitProgress)
        assertEquals(60L, over.excess)
        assertNull(over.remaining)
        val match = requireNotNull(state.withShares { copy(exact = mapOf("ana" to "7,00", "bea" to "5,40")) }.splitProgress)
        assertTrue(match.matched)
        assertNull(match.remaining)
        assertNull(match.excess)
    }

    @Test
    fun usesOnlySelectedPeopleAndRejectsMissingOrInvalidAmounts() {
        assertEquals(700L, state.withShares { copy(selected = setOf("ana")) }.splitProgress?.assigned)
        assertNull(state.withShares { copy(selected = emptySet()) }.splitProgress)
        assertNull(state.withShares { copy(mode = ExpenseSplit.EQUAL) }.splitProgress)
        assertNull(state.copy(amount = "").splitProgress)
        for (text in listOf("", "-1", "1,234")) {
            val invalid = state.withShares { copy(exact = exact + ("bea" to text)) }
            assertNull(invalid.splitProgress)
            assertEquals(setOf("bea"), invalid.invalidShareIds)
        }
        assertTrue(state.invalidShareIds.isEmpty())
    }

    @Test
    fun neverWrapsAnOverflowIntoAMisleadingRemainingAmount() {
        val large = state.copy(amount = "92233720368547758,07").withShares {
            copy(exact = mapOf("ana" to "92233720368547758,07", "bea" to "0,01"))
        }
        assertNull(large.splitProgress)
        assertEquals(Long.MAX_VALUE, large.withShares { copy(exact = exact + ("bea" to "0")) }.splitProgress?.assigned)
    }
}
