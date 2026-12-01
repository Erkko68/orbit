package com.orbit.app.feature.spacetemplate

import com.orbit.app.core.PlanDraft
import com.orbit.app.core.designsystem.ComposeTest
import com.orbit.app.domain.model.SpaceTemplate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The template's words come from the string resources, which is real I/O: the tests wait for the plan, not the clock. */
@OptIn(ExperimentalCoroutinesApi::class)
class SpaceTemplateViewModelTest : ComposeTest() {
    private val plan = PlanDraft()
    private lateinit var viewModel: SpaceTemplateViewModel

    @BeforeTest
    fun setup() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        viewModel = SpaceTemplateViewModel(plan)
    }

    @AfterTest
    fun teardown() {
        Dispatchers.resetMain()
    }

    @Test
    fun startsWithNothingProposed() {
        assertFalse(viewModel.uiState.value.planReady)
        assertNull(plan.review.value)
    }

    @Test
    fun choosingATemplateProposesItsPlanInThePhonesLanguageWithNothingAcceptedYet() = runTest {
        viewModel.choose(SpaceTemplate.TRIP)
        viewModel.uiState.first { it.planReady }
        val review = assertNotNull(plan.review.value)
        assertEquals("Trip", review.space?.name)
        assertTrue(review.proposals.isNotEmpty())
        assertTrue(review.accepted.isEmpty())
    }

    @Test
    fun choosingAnotherTemplateReplacesThePlan() = runTest {
        viewModel.choose(SpaceTemplate.FLAT)
        plan.review.first { it?.space?.name == "Flat" }
        viewModel.choose(SpaceTemplate.TEAM)
        plan.review.first { it?.space?.name == "Team" }
    }
}
