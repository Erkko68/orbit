package com.orbit.app.core.designsystem.component

import androidx.activity.ComponentDialog
import androidx.compose.material3.Text
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runComposeUiTest
import com.orbit.app.core.designsystem.ComposeTest
import com.orbit.app.core.designsystem.theme.OrbitTheme
import org.robolectric.shadows.ShadowDialog
import kotlin.test.*

@OptIn(ExperimentalTestApi::class)
class OrbitSheetDismissalTest : ComposeTest() {
    @Test
    fun systemBackCancelsWithoutConfirming() = verify(Route.BACK)

    @Test
    fun tappingOutsideCancelsWithoutConfirming() = verify(Route.OUTSIDE)

    @Test
    fun swipingDownCancelsWithoutConfirming() = verify(Route.SWIPE)

    @Test
    fun pendingWriteBlocksEveryDismissalRoute() = runComposeUiTest {
        var dismissed = 0
        setContent {
            OrbitTheme {
                OrbitSheet(
                    "Who",
                    "Close",
                    { dismissed++ },
                    handleSystemBack = true,
                    dismissEnabled = false
                ) { Text("Members") }
            }
        }
        runOnIdle { (ShadowDialog.getLatestDialog() as ComponentDialog).onBackPressedDispatcher.onBackPressed() }
        onNode(isDialog()).performTouchInput { click(Offset(10f, 10f)) }
        onNode(isDialog()).performTouchInput { swipeDown(startY = height * 0.8f, endY = height - 1f) }
        waitForIdle()
        assertEquals(0, dismissed)
        onNodeWithText("Who").assertIsDisplayed()
    }

    @Test
    fun systemBackOnANestedPageReturnsToItsParent() = runComposeUiTest {
        var returned = 0
        var dismissed = 0
        setContent {
            OrbitTheme {
                OrbitSheet(
                    "Time",
                    "Close",
                    { dismissed++ },
                    handleSystemBack = true,
                    backDescription = "Back",
                    onBack = { returned++ }) { Text("Pick a time") }
            }
        }
        runOnIdle { (ShadowDialog.getLatestDialog() as ComponentDialog).onBackPressedDispatcher.onBackPressed() }
        waitForIdle()
        assertEquals(1, returned)
        assertEquals(0, dismissed)
    }

    @Test
    fun ordinarySheetsKeepTheirDefaultSystemBackDismissal() = runComposeUiTest {
        var returned = 0
        var dismissed = 0
        setContent {
            OrbitTheme {
                OrbitSheet(
                    "Options",
                    "Close",
                    { dismissed++ },
                    backDescription = "Back",
                    onBack = { returned++ }) { Text("Options body") }
            }
        }
        runOnIdle { (ShadowDialog.getLatestDialog() as ComponentDialog).onBackPressedDispatcher.onBackPressed() }
        waitForIdle()
        assertEquals(1, dismissed)
        assertEquals(0, returned)
    }

    private fun verify(route: Route) = runComposeUiTest {
        var dismissed = 0
        var saved = 0
        setContent {
            OrbitTheme {
                OrbitSheet(
                    "Who",
                    "Close",
                    { dismissed++ },
                    handleSystemBack = true,
                    confirmText = "Save",
                    onConfirm = { saved++ }) { Text("Members") }
            }
        }
        when (route) {
            Route.BACK -> runOnIdle { (ShadowDialog.getLatestDialog() as ComponentDialog).onBackPressedDispatcher.onBackPressed() }
            Route.OUTSIDE -> onNode(isDialog()).performTouchInput { click(Offset(10f, 10f)) }
            Route.SWIPE -> onNodeWithText("Who").performTouchInput { swipeDown(endY = height + 200f) }
        }
        waitForIdle()
        assertEquals(1, dismissed)
        assertEquals(0, saved)
    }

    private enum class Route { BACK, OUTSIDE, SWIPE }
}
