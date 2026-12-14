package com.orbit.app.feature.expense.split

import com.orbit.app.core.MoneyLocale
import com.orbit.app.domain.usecase.ExpenseSplit
import com.orbit.app.domain.usecase.SplitLine
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class SharesDraftTest {
    private val locale = MoneyLocale(",", ".")
    private val everyone = setOf("ana", "bea")
    private val equal = SharesDraft(selected = everyone)
    private val exact = SharesDraft(ExpenseSplit.EXACT, everyone, exact = mapOf("ana" to "7,00", "bea" to "3,00"))

    private fun SharesDraft.to(mode: ExpenseSplit, split: Map<String, Long>?) = withMode(mode, split, locale, 2)

    @Test
    fun aNewOneIsEvenBetweenEveryone() {
        assertEquals(equal, SharesDraft.of(null, null, everyone, locale, 2))
    }

    @Test
    fun opensOnTheSavedSharesAndWhoWasAutomatic() {
        val plain = SharesDraft.of(mapOf("ana" to 1000L), null, everyone, locale, 2)
        assertEquals(SharesDraft(ExpenseSplit.EXACT, setOf("ana"), exact = mapOf("ana" to "10,00")), plain)

        // Someone whose share came to nothing is only in the allocation.
        val allocated = SharesDraft.of(mapOf("ana" to 1000L), mapOf("ana" to false, "bea" to true), everyone, locale, 2)
        assertEquals(everyone, allocated.selected)
        assertEquals(mapOf("ana" to "10,00", "bea" to "0,00"), allocated.exact)
        assertEquals(setOf("bea"), allocated.automatic)
        assertFalse(allocated.changed)
    }

    @Test
    fun writesAmountsInTheCurrencysOwnDecimals() {
        assertEquals("1000", SharesDraft.of(mapOf("ana" to 1000L), null, everyone, locale, 0).exact["ana"])
        val converted = exact.copy(mode = ExpenseSplit.WEIGHTS).withMode(ExpenseSplit.EXACT, mapOf("ana" to 7L, "bea" to 3L), locale, 0)
        assertEquals(mapOf("ana" to "7", "bea" to "3"), converted.exact)
    }

    @Test
    fun pickingTheSameModeOnlyClosesThePicker() {
        assertEquals(exact, exact.openPicker().to(ExpenseSplit.EXACT, null))
    }

    @Test
    fun customStartsAllAutomaticFromEqual() {
        val custom = equal.openPicker().to(ExpenseSplit.PERCENTAGES, null)

        assertEquals(everyone, custom.automatic)
        assertTrue(custom.percentages.isEmpty())
        assertTrue(custom.changed)
        assertFalse(custom.picking)
    }

    @Test
    fun convertsBetweenTheCustomModesKeepingWhoIsAutomatic() {
        val split = mapOf("ana" to 700L, "bea" to 300L)
        val percentages = exact.copy(automatic = setOf("bea")).to(ExpenseSplit.PERCENTAGES, split)

        assertEquals(mapOf("ana" to "70,00", "bea" to "30,00"), percentages.percentages)
        assertTrue(percentages.exact.isEmpty())
        assertEquals(setOf("bea"), percentages.automatic)
        assertEquals(mapOf("ana" to "7,00", "bea" to "3,00"), percentages.to(ExpenseSplit.EXACT, split).exact)
    }

    @Test
    fun nobodyIsAutomaticComingFromWeightsOrLines() {
        for (mode in listOf(ExpenseSplit.WEIGHTS, ExpenseSplit.LINES)) {
            val draft = SharesDraft(mode, everyone).to(ExpenseSplit.EXACT, mapOf("ana" to 700L, "bea" to 300L))
            assertEquals(mapOf("ana" to "7,00", "bea" to "3,00"), draft.exact)
            assertTrue(draft.automatic.isEmpty())
        }
    }

    @Test
    fun aSplitThatIsNotValidYetStaysWithWhy() {
        val failed = exact.openPicker().to(ExpenseSplit.PERCENTAGES, null)

        assertEquals(exact.copy(conversionFailed = true), failed)
        // Nothing is converted to these, so they never fail.
        assertEquals(ExpenseSplit.EQUAL, exact.to(ExpenseSplit.EQUAL, null).mode)
        assertFalse(exact.to(ExpenseSplit.WEIGHTS, null).conversionFailed)
    }

    @Test
    fun someoneBackKeepsTheirShareAndSomeoneNewIsAutomaticOnlyInACustomSplit() {
        val without = exact.withToggled("bea")
        assertEquals(setOf("ana"), without.selected)
        assertTrue(without.changed)
        assertEquals(exact.copy(changed = true), without.withToggled("bea"))

        assertEquals(setOf("marc"), exact.withToggled("marc").automatic)
        assertTrue(equal.withToggled("marc").automatic.isEmpty())
    }

    @Test
    fun typingMakesAShareManualAndItCanGoBack() {
        val automatic = exact.copy(automatic = everyone)
        assertEquals(mapOf("ana" to "", "bea" to ""), automatic.inputs)

        val typed = automatic.withShare("ana", "5,00")
        assertEquals(mapOf("ana" to "5,00", "bea" to ""), typed.inputs)
        assertEquals(mapOf("ana" to false, "bea" to true), typed.customAllocation)
        assertTrue(typed.changed)
        assertEquals(everyone, typed.withAutomatic("ana").automatic)
    }

    @Test
    fun eachModeKeepsWhatIsTypedInIt() {
        assertEquals("60", exact.copy(mode = ExpenseSplit.PERCENTAGES).withShare("ana", "60").percentages["ana"])
        val weights = exact.copy(mode = ExpenseSplit.WEIGHTS)
        assertEquals(mapOf("ana" to "1", "bea" to "1"), weights.inputs)
        assertEquals(mapOf("ana" to "2", "bea" to "1"), weights.withShare("ana", "2").inputs)
    }

    @Test
    fun refusesWhatAShareCannotHold() {
        assertSame(exact, exact.withShare("ana", "7x"))
        assertSame(exact, exact.withShare("ana", "7,00"))
        assertSame(exact, exact.withShare("marc", "1,00"))
        assertSame(exact, exact.withAutomatic("marc"))
        val weights = exact.copy(mode = ExpenseSplit.WEIGHTS)
        assertSame(weights, weights.withShare("ana", "1,5"))
        assertSame(weights, weights.withAutomatic("ana"))
        for (mode in listOf(ExpenseSplit.EQUAL, ExpenseSplit.LINES)) {
            val draft = SharesDraft(mode, everyone)
            assertSame(draft, draft.withShare("ana", "5"))
            assertNull(draft.customAllocation)
        }
    }

    @Test
    fun readsWhatWasTypedAsNumbers() {
        fun values(draft: SharesDraft) = draft.numbers(1000L, emptyList(), locale, 2).values

        assertEquals(mapOf("ana" to 700L, "bea" to 300L), values(exact))
        assertEquals(mapOf<String, Long?>("ana" to null, "bea" to null), values(equal))
        val percentages =
            SharesDraft(ExpenseSplit.PERCENTAGES, everyone, percentages = mapOf("ana" to "100", "bea" to "100,01"))
        assertEquals(mapOf("ana" to 10_000L, "bea" to null), values(percentages))
        val weights = SharesDraft(ExpenseSplit.WEIGHTS, everyone, weights = mapOf("ana" to ""))
        assertEquals(mapOf("ana" to null, "bea" to 1L), values(weights))

        val lines = listOf(SplitLine(1000L, setOf("ana")))
        val byLine = SharesDraft(ExpenseSplit.LINES, everyone).numbers(1000L, lines, locale, 2)
        assertEquals(mapOf("ana" to 1000L), byLine.split?.filterValues { it > 0 })
    }
}
