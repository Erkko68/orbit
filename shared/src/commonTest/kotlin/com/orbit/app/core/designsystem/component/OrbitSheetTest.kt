package com.orbit.app.core.designsystem.component

import androidx.compose.material3.Text
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runComposeUiTest
import com.orbit.app.core.designsystem.ComposeTest
import com.orbit.app.core.designsystem.theme.OrbitTheme
import kotlin.test.*

@OptIn(ExperimentalTestApi::class)
class OrbitSheetTest : ComposeTest() {
    @Test
    fun saveAndCloseAreSeparateActions() = runComposeUiTest {
        var saved = 0
        var dismissed = 0
        setContent {
            OrbitTheme {
                OrbitSheet(
                    "Who",
                    "Close",
                    { dismissed++ },
                    confirmText = "Save",
                    onConfirm = { saved++ }) { Text("Members") }
            }
        }
        onNodeWithText("Save").performScrollTo().performClick()
        assertEquals(1, saved)
        assertEquals(0, dismissed)
        onNodeWithContentDescription("Close").performClick()
        waitForIdle()
        assertEquals(1, dismissed)
        assertEquals(1, saved)
    }

    @Test
    fun pendingWriteDisablesCloseBackAndConfirmation() = runComposeUiTest {
        var actions = 0
        setContent {
            OrbitTheme {
                OrbitSheet(
                    "Who", "Close", { actions++ }, backDescription = "Back", onBack = { actions++ },
                    confirmText = "Save", onConfirm = { actions++ }, confirmEnabled = false, dismissEnabled = false,
                ) { Text("Members") }
            }
        }
        onNodeWithText("Save").performScrollTo().assertIsNotEnabled()
        onNodeWithContentDescription("Close").assertIsNotEnabled()
        onNodeWithContentDescription("Back").assertIsNotEnabled()
        assertEquals(0, actions)
    }

    @Test
    fun nestedBackDoesNotConfirmOrDismissTheSheet() = runComposeUiTest {
        var back = 0
        var dismissed = 0
        setContent {
            OrbitTheme {
                OrbitSheet(
                    "Time",
                    "Close",
                    { dismissed++ },
                    backDescription = "Back",
                    onBack = { back++ }) { Text("Pick a time") }
            }
        }
        onNodeWithContentDescription("Back").performClick()
        assertEquals(1, back)
        assertEquals(0, dismissed)
    }
}
