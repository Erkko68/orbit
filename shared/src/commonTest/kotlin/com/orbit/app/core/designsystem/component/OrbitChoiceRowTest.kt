package com.orbit.app.core.designsystem.component

import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runComposeUiTest
import com.orbit.app.core.designsystem.ComposeTest
import com.orbit.app.core.designsystem.theme.OrbitTheme
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class OrbitChoiceRowTest : ComposeTest() {
    @Test
    fun labelAndCheckOfferTheSameActionAndDisabledChoiceDoesNothing() = runComposeUiTest {
        var clicks = 0
        setContent {
            OrbitTheme {
                OrbitGroup(listOf(true, false), key = { it }) { enabled ->
                    OrbitChoiceRow(if (enabled) "Profile" else "Expenses", true, { clicks++ }, enabled = enabled)
                }
            }
        }
        onNodeWithText("Profile").performClick()
        onNodeWithContentDescription("Profile").assertIsOn().performClick()
        assertEquals(2, clicks)
        onNodeWithContentDescription("Expenses").assertIsNotEnabled().performClick()
        assertEquals(2, clicks)
    }
}
