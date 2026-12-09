package com.orbit.app.domain.usecase

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SplitDraftTest {
    private val ids = setOf("a", "b", "c")

    @Test
    fun equalSplitsEvenlyAndIgnoresValues() {
        val draft = SplitDraft(100, ExpenseSplit.EQUAL, ids, values = mapOf("a" to null))
        assertEquals(mapOf("a" to 34L, "b" to 33L, "c" to 33L), draft.split)
        assertTrue(draft.invalidIds.isEmpty())
        assertNull(draft.progress)
        assertTrue(draft.automaticIds.isEmpty())
    }

    @Test
    fun noTotalOrNobodyIsNoSplit() {
        assertNull(SplitDraft(null, ExpenseSplit.EQUAL, ids).split)
        assertNull(SplitDraft(100, ExpenseSplit.EQUAL, emptySet()).split)
        assertNull(SplitDraft(null, ExpenseSplit.EXACT, ids).progress)
        assertNull(SplitDraft(100, ExpenseSplit.EXACT, emptySet()).progress)
    }

    @Test
    fun exactAmountsMustAddUp() {
        val values = mapOf("a" to 60L, "b" to 40L)
        val draft = SplitDraft(100, ExpenseSplit.EXACT, setOf("a", "b"), values = values)
        assertEquals(values, draft.split)
        assertTrue(draft.progress!!.matched)
        val short = draft.copy(values = mapOf("a" to 60L, "b" to 30L))
        assertNull(short.split)
        assertEquals(10L, short.progress!!.remaining)
        val over = draft.copy(values = mapOf("a" to 60L, "b" to 50L))
        assertEquals(10L, over.progress!!.excess)
        assertEquals(mapOf("a" to 60L, "b" to 0L), over.shares(null) + ("b" to 0L))
    }

    @Test
    fun exactSharesShowWhatWasTyped() {
        val draft = SplitDraft(100, ExpenseSplit.EXACT, setOf("a", "b"), values = mapOf("a" to 70L, "b" to 20L))
        assertEquals(mapOf("a" to 70L, "b" to 20L), draft.shares())
        val other = SplitDraft(100, ExpenseSplit.WEIGHTS, setOf("a", "b"), values = mapOf("a" to 3L, "b" to 1L))
        assertEquals(mapOf("a" to 75L, "b" to 25L), other.shares())
        assertEquals(mapOf("a" to 0L, "b" to 0L), other.shares(null))
    }

    @Test
    fun invalidInputHasNoSplitAndIsReported() {
        val draft = SplitDraft(100, ExpenseSplit.EXACT, setOf("a", "b"), values = mapOf("a" to 50L, "b" to null))
        assertEquals(setOf("b"), draft.invalidIds)
        assertNull(draft.split)
        assertNull(draft.progress)
        assertNull(draft.automaticPercentage)
        // A missing value is as invalid as a null one.
        assertEquals(setOf("a", "b"), draft.copy(values = emptyMap()).invalidIds)
    }

    @Test
    fun automaticPeopleShareWhatIsLeft() {
        val draft = SplitDraft(
            100, ExpenseSplit.EXACT, ids, automatic = setOf("b", "c"),
            values = mapOf("a" to 40L, "b" to null, "c" to null),
        )
        assertEquals(setOf("b", "c"), draft.automaticIds)
        assertTrue(draft.invalidIds.isEmpty())
        assertEquals(mapOf("a" to 40L, "b" to 30L, "c" to 30L), draft.split)
        assertEquals(100L, draft.progress!!.assigned)
        assertEquals(mapOf("a" to 40L, "b" to 30L, "c" to 30L), draft.shares())
    }

    @Test
    fun automaticIsIgnoredOutsideCustomModes() {
        val draft = SplitDraft(
            90, ExpenseSplit.WEIGHTS, ids, automatic = setOf("a"),
            values = mapOf("a" to 1L, "b" to 1L, "c" to 1L),
        )
        assertTrue(draft.automaticIds.isEmpty())
        assertEquals(mapOf("a" to 30L, "b" to 30L, "c" to 30L), draft.split)
    }

    @Test
    fun percentagesAddUpToHundred() {
        val draft = SplitDraft(
            1000, ExpenseSplit.PERCENTAGES, setOf("a", "b"),
            values = mapOf("a" to 2500L, "b" to 7500L),
        )
        assertEquals(mapOf("a" to 250L, "b" to 750L), draft.split)
        assertEquals(HUNDRED_PERCENT, draft.progress!!.total)
        assertTrue(draft.progress!!.matched)
        assertNull(draft.copy(values = mapOf("a" to 2500L, "b" to 5000L)).split)
        // Percentages are a share of 100 %, with or without a total.
        assertEquals(HUNDRED_PERCENT, draft.copy(total = null).progress!!.total)
    }

    @Test
    fun automaticPercentageIsWhatTheManualOnesLeave() {
        val draft = SplitDraft(
            1000, ExpenseSplit.PERCENTAGES, ids, automatic = setOf("b", "c"),
            values = mapOf("a" to 4000L, "b" to null, "c" to null),
        )
        assertEquals(3000L, draft.automaticPercentage)
        assertEquals(mapOf("a" to 400L, "b" to 300L, "c" to 300L), draft.split)
        // Over 100 % leaves nothing to label.
        assertNull(draft.copy(values = mapOf("a" to 10_001L, "b" to null, "c" to null)).automaticPercentage)
        assertNull(draft.copy(values = mapOf("a" to 4000L, "b" to null, "c" to null), automatic = emptySet()).automaticPercentage)
    }

    @Test
    fun weightsSplitByProportion() {
        val draft = SplitDraft(
            100, ExpenseSplit.WEIGHTS, setOf("a", "b"),
            values = mapOf("a" to 2L, "b" to 1L),
        )
        assertEquals(mapOf("a" to 67L, "b" to 33L), draft.split)
        assertNull(draft.progress)
        assertNull(draft.copy(values = mapOf("a" to 0L, "b" to 0L)).split)
    }

    @Test
    fun overflowingExactAmountsHaveNoProgress() {
        val draft = SplitDraft(
            100, ExpenseSplit.EXACT, setOf("a", "b"),
            values = mapOf("a" to Long.MAX_VALUE, "b" to 1L),
        )
        assertNull(draft.progress)
        assertNull(draft.split)
        assertFalse(draft.invalidIds.isNotEmpty())
    }

    @Test
    fun progressCountsAutomaticPeopleAsCoveringTheRest() {
        val draft = SplitDraft(
            100, ExpenseSplit.EXACT, setOf("a", "b"), automatic = setOf("b"),
            values = mapOf("a" to 120L, "b" to null),
        )
        assertEquals(20L, draft.progress!!.excess)
        assertNull(draft.split)
    }
}
