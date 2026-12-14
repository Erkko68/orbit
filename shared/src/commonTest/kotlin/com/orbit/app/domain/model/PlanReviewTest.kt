package com.orbit.app.domain.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PlanReviewTest {
    private val review = PlanReview.of(
        Plan(SpaceProposal("Flat 4B", accent = 1), listOf(NewItem("Bins"), NewItem("Groceries"))),
    )

    @Test
    fun startsWithEveryProposalStillToDecide() {
        assertEquals(listOf("proposal-0", "proposal-1"), review.proposals.map { it.id })
        assertEquals(SpaceProposal("Flat 4B", accent = 1), review.space)
        assertTrue(review.accepted.isEmpty())
    }

    @Test
    fun acceptsOneAndTakesItBack() {
        val accepted = review.accept("proposal-1", true)
        assertEquals(listOf("proposal-1"), accepted.accepted.map { it.id })
        assertTrue(accepted.accept("proposal-1", false).accepted.isEmpty())
    }

    @Test
    fun acceptAllAcceptsTheRest() {
        assertEquals(2, review.accept("proposal-0", true).acceptAll().accepted.size)
    }

    @Test
    fun anEditReplacesTheItemAndAcceptsIt() {
        val edited = review.edit("proposal-0", NewItem("Take the bins out"))
        assertEquals(listOf(NewItem("Take the bins out")), edited.accepted.map { it.item })
        assertEquals(NewItem("Groceries"), edited.proposals[1].item)
    }

    @Test
    fun removingTakesItOutOfThePlan() {
        assertEquals(listOf("proposal-1"), review.remove("proposal-0").proposals.map { it.id })
    }

    @Test
    fun anAdjustmentMarksWhatChangedAndAcceptsIt() {
        val adjusted = review.acceptAll().adjust(
            listOf(AdjustedProposal("proposal-0", NewItem("Bins")), AdjustedProposal("proposal-1", NewItem("Shop"))),
        )

        assertEquals(listOf("Bins", "Shop"), adjusted.accepted.map { it.item.title })
        assertEquals(listOf(null, ProposalChange.CHANGED), adjusted.proposals.map { it.change })
    }

    @Test
    fun whatWasLeftOutStaysOutAfterAnAdjustment() {
        val adjusted = review.accept("proposal-0", true).adjust(listOf(AdjustedProposal("proposal-0", NewItem("Bins"))))

        assertEquals(listOf("proposal-0"), adjusted.proposals.map { it.id })
    }

    @Test
    fun aNewProposalNeverTakesAnIdAnotherHad() {
        val first = review.acceptAll().adjust(listOf(AdjustedProposal(null, NewItem("Dinner"))))
        val second = first.adjust(listOf(AdjustedProposal("proposal-2", NewItem("Dinner")), AdjustedProposal(null, NewItem("Party"))))

        assertEquals(listOf("proposal-2"), first.proposals.map { it.id })
        assertEquals(listOf("proposal-2", "proposal-3"), second.proposals.map { it.id })
        assertEquals(listOf(null, ProposalChange.ADDED), second.proposals.map { it.change })
    }

    @Test
    fun anIdNamedTwiceCountsOnce() {
        val adjusted = review.acceptAll()
            .adjust(listOf(AdjustedProposal("proposal-0", NewItem("Bins")), AdjustedProposal("proposal-0", NewItem("Bins"))))

        assertEquals(listOf("proposal-0", "proposal-2"), adjusted.proposals.map { it.id })
        assertEquals(ProposalChange.ADDED, adjusted.proposals[1].change)
    }
}
