package com.orbit.app.core.designsystem.component

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import com.orbit.app.core.designsystem.ComposeTest
import com.orbit.app.core.designsystem.theme.OrbitTheme
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class OrbitSwitchRowTest : ComposeTest() {
    @Test
    fun theWholeRowToggles() = runComposeUiTest {
        var on by mutableStateOf(false)
        setContent {
            OrbitTheme {
                OrbitSwitchRow("Send invitations", checked = on, onCheckedChange = { on = it }, supporting = "Share codes")
            }
        }
        onNodeWithText("Send invitations").assertIsOff()
        onNodeWithText("Share codes").performClick()
        onNodeWithText("Send invitations").assertIsOn()
    }

    @Test
    fun onlyShowsWhenDisabled() = runComposeUiTest {
        var on by mutableStateOf(true)
        setContent {
            OrbitTheme {
                OrbitSwitchRow("Add expenses", checked = on, onCheckedChange = { on = it }, enabled = false)
            }
        }
        onNodeWithText("Add expenses").assertIsNotEnabled().performClick()
        onNodeWithText("Add expenses").assertIsOn()
    }
}
