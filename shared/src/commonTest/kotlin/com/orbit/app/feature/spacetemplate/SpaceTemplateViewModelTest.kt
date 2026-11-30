package com.orbit.app.feature.spacetemplate

import com.orbit.app.core.PlanDraft
import com.orbit.app.domain.model.SpaceTemplate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SpaceTemplateViewModelTest {
    private val plan = PlanDraft()
    private val viewModel = SpaceTemplateViewModel(plan)

    @Test
    fun startsWithNothingProposed() {
        assertFalse(viewModel.uiState.value.planReady)
        assertNull(plan.review.value)
    }

    @Test
    fun choosingATemplateProposesItsPlanForReviewWithNothingAcceptedYet() {
        viewModel.choose(SpaceTemplate.TRIP) { "text-${it.name}" }
        val review = assertNotNull(plan.review.value)
        assertEquals("text-TRIP", review.space?.name)
        assertTrue(review.proposals.isNotEmpty())
        assertTrue(review.accepted.isEmpty())
        assertTrue(viewModel.uiState.value.planReady)
    }

    @Test
    fun choosingAnotherTemplateReplacesThePlan() {
        viewModel.choose(SpaceTemplate.FLAT) { "text-${it.name}" }
        viewModel.choose(SpaceTemplate.TEAM) { "text-${it.name}" }
        assertEquals("text-TEAM", plan.review.value?.space?.name)
    }
}
