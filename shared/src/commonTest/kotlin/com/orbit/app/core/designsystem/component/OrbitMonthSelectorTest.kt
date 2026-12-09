package com.orbit.app.core.designsystem.component

import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import com.orbit.app.core.designsystem.ComposeTest
import com.orbit.app.core.designsystem.theme.OrbitTheme
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class OrbitMonthSelectorTest : ComposeTest() {
    @Test
    fun showsTheLabelAndInvokesEachNavigationAction() = runComposeUiTest {
        var previous = 0
        var next = 0
        setContent {
            OrbitTheme {
                OrbitMonthSelector("December 2026", "Previous month", { previous++ }, "Next month", { next++ })
            }
        }
        onNodeWithText("December 2026").assertIsDisplayed()
        onNodeWithContentDescription("Previous month").performClick()
        onNodeWithContentDescription("Next month").performClick()
        assertEquals(1, previous)
        assertEquals(1, next)
    }

    @Test
    fun offersTheWayBackToTodayOnlyWhenAsked() = runComposeUiTest {
        var today = 0
        var label by mutableStateOf<String?>(null)
        setContent {
            OrbitTheme {
                OrbitMonthSelector("December 2026", "Previous", {}, "Next", {}, todayLabel = label, onToday = { today++ })
            }
        }
        onNodeWithText("Today").assertDoesNotExist()

        label = "Today"
        onNodeWithText("Today").performClick()

        assertEquals(1, today)
    }
}
