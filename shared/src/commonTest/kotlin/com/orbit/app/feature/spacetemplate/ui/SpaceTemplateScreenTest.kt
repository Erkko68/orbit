package com.orbit.app.feature.spacetemplate.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import com.orbit.app.core.PlanDraft
import com.orbit.app.core.designsystem.ComposeTest
import com.orbit.app.core.designsystem.theme.OrbitTheme
import com.orbit.app.feature.spacetemplate.SpaceTemplateViewModel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@OptIn(ExperimentalTestApi::class)
class SpaceTemplateScreenTest : ComposeTest() {
    @Test
    fun listsTheFourTemplatesAndOpensTheReviewWithTheChosenOnesPlanInTheLanguage() = runComposeUiTest {
        val plan = PlanDraft()
        var ready = 0
        setContent {
            OrbitTheme {
                SpaceTemplateScreen(
                    onBack = {},
                    onPlanReady = { ready++ },
                    viewModel = SpaceTemplateViewModel(plan),
                )
            }
        }
        listOf("Flat", "Family", "Trip", "Team").forEach { onNodeWithText(it).performScrollTo().assertIsDisplayed() }
        assertNull(plan.review.value)
        onNodeWithText("Trip").performScrollTo().performClick()
        waitForIdle()
        assertEquals(1, ready)
        assertEquals("Trip", plan.review.value?.space?.name)
        assertEquals(
            listOf("Book the accommodation", "Book the transport", "Packing list", "Plan the activities"),
            plan.review.value?.proposals?.map { it.item.title },
        )
    }

    @Test
    fun goesBack() = runComposeUiTest {
        var back = 0
        setContent {
            OrbitTheme {
                SpaceTemplateScreen(
                    onBack = { back++ },
                    onPlanReady = {},
                    viewModel = SpaceTemplateViewModel(PlanDraft()),
                )
            }
        }
        onNodeWithContentDescription("Back").performClick()
        assertEquals(1, back)
    }
}
