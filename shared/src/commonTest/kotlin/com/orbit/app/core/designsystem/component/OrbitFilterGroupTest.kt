package com.orbit.app.core.designsystem.component

import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runComposeUiTest
import com.orbit.app.core.designsystem.ComposeTest
import com.orbit.app.core.designsystem.theme.OrbitTheme
import kotlin.test.assertEquals
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class OrbitFilterGroupTest : ComposeTest() {
    @Test
    fun showsTheGroupAndForwardsTheChosenOption() = runComposeUiTest {
        var selected: Int? = null
        setContent {
            OrbitTheme {
                OrbitFilterGroup(
                    "Person",
                    listOf(OrbitFilterOption("All", true), OrbitFilterOption("Mine", false)),
                    { selected = it })
            }
        }
        onNodeWithText("Person").assertIsDisplayed()
        onNodeWithText("All").assertIsSelected()
        onNodeWithText("Mine").performClick()
        assertEquals(1, selected)
    }
}
