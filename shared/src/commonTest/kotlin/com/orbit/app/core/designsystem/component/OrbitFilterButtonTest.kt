package com.orbit.app.core.designsystem.component

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTouchHeightIsEqualTo
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.orbit.app.core.designsystem.ComposeTest
import com.orbit.app.core.designsystem.theme.OrbitTheme
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class OrbitFilterButtonTest : ComposeTest() {
    @Test
    fun opensTheFiltersAndShowsHowManyAreOn() = runComposeUiTest {
        var opened = 0
        setContent { OrbitTheme { OrbitFilterButton(2, "Filters · 2", { opened++ }) } }

        onNodeWithText("2").assertIsDisplayed()
        onNodeWithContentDescription("Filters · 2").assertTouchHeightIsEqualTo(48.dp).performClick()

        assertEquals(1, opened)
    }

    @Test
    fun withNoFilterOnItHasNoBadge() = runComposeUiTest {
        setContent { OrbitTheme { OrbitFilterButton(0, "Filters", {}) } }

        onNodeWithContentDescription("Filters").assertIsDisplayed()
        onNodeWithText("0").assertDoesNotExist()
    }
}
