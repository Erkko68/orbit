package com.orbit.app.core.designsystem.component

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.v2.runComposeUiTest
import com.orbit.app.core.designsystem.ComposeTest
import com.orbit.app.core.designsystem.theme.OrbitTheme
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals

/** Pixels a test swipe travels: well past, and well short of, the distance that turns the page. */
private const val LONG_SWIPE = 400f
private const val SHORT_SWIPE = 10f

@OptIn(ExperimentalTestApi::class)
class OrbitMonthTest : ComposeTest() {
    @Test
    fun showsTheMonthMarksDaysAndPicksOne() = runComposeUiTest {
        var selected by mutableStateOf(LocalDate(2026, 11, 10))
        var moves = 0
        setContent {
            OrbitTheme {
                OrbitMonth(
                    month = LocalDate(2026, 11, 1),
                    today = LocalDate(2026, 11, 10),
                    selected = selected,
                    days = mapOf(
                        LocalDate(2026, 11, 20) to OrbitMonthDay(5, OrbitMonthStatus.Late, "5 tasks, 1 late"),
                        LocalDate(2026, 11, 9) to OrbitMonthDay(2, OrbitMonthStatus.Done, "2 tasks, all done"),
                    ),
                    onSelect = { selected = it },
                    previousLabel = "Previous month",
                    onPrevious = { moves-- },
                    nextLabel = "Next month",
                    onNext = { moves++ },
                )
            }
        }

        onNodeWithText("November 2026").assertIsDisplayed()
        onNodeWithText("30").assertIsDisplayed()
        onNodeWithText("31").assertDoesNotExist()
        onNodeWithText("10").assertIsSelected()
        onNode(hasText("20") and SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "5 tasks, 1 late"))
            .assertIsDisplayed()

        onNode(hasText("9") and SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "2 tasks, all done"))
            .assertIsDisplayed()

        onNodeWithText("20").performClick()
        assertEquals(LocalDate(2026, 11, 20), selected)
        onNodeWithText("20").assertIsSelected()

        onNodeWithContentDescription("Next month").performClick()
        onNodeWithContentDescription("Previous month").performClick()
        onNodeWithContentDescription("Previous month").performClick()
        assertEquals(-1, moves)
    }

    @Test
    fun swipingTheMonthTurnsThePageAsTheArrowsDo() = runComposeUiTest {
        var moves = 0
        setContent {
            OrbitTheme {
                OrbitMonth(
                    month = LocalDate(2026, 11, 1),
                    today = null,
                    selected = null,
                    days = emptyMap(),
                    onSelect = {},
                    previousLabel = "Previous month",
                    onPrevious = { moves-- },
                    nextLabel = "Next month",
                    onNext = { moves++ },
                )
            }
        }

        // A swipe much longer than the day it starts on, in either direction.
        onNodeWithText("15").performTouchInput { swipe(center, center.copy(x = center.x - LONG_SWIPE)) }
        assertEquals(1, moves)
        onNodeWithText("15").performTouchInput { swipe(center, center.copy(x = center.x + LONG_SWIPE)) }
        onNodeWithText("15").performTouchInput { swipe(center, center.copy(x = center.x + LONG_SWIPE)) }
        assertEquals(-1, moves)
    }

    @Test
    fun aShortDragDoesNotTurnThePage() = runComposeUiTest {
        var moves = 0
        setContent {
            OrbitTheme {
                OrbitMonth(
                    month = LocalDate(2026, 11, 1),
                    today = null,
                    selected = null,
                    days = emptyMap(),
                    onSelect = {},
                    previousLabel = "Previous month",
                    onPrevious = { moves-- },
                    nextLabel = "Next month",
                    onNext = { moves++ },
                )
            }
        }

        onNodeWithText("15").performTouchInput { swipe(center, center.copy(x = center.x - SHORT_SWIPE)) }
        assertEquals(0, moves)
    }
}
