package com.orbit.app.core.designsystem.component

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.orbit.app.core.designsystem.ComposeTest
import com.orbit.app.core.designsystem.theme.OrbitTheme
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class OrbitSegmentedButtonsTest : ComposeTest() {
    @Test
    fun picksOneOptionAndSaysWhichIsSelected() = runComposeUiTest {
        var selected by mutableStateOf<Int?>(1)
        setContent {
            OrbitTheme { OrbitSegmentedButtons(listOf("Mine", "Everyone"), selected, { selected = it }) }
        }
        onNodeWithText("Everyone").assertIsSelected()
        onNodeWithText("Mine").assertIsNotSelected().assertHeightIsAtLeast(48.dp).performClick()

        onNodeWithText("Mine").assertIsSelected()
        onNodeWithText("Everyone").assertIsNotSelected()
    }

    @Test
    fun aChoiceMadeElsewhereLeavesEveryOptionPlain() = runComposeUiTest {
        setContent { OrbitTheme { OrbitSegmentedButtons(listOf("Mine", "Everyone"), null, {}) } }

        onNodeWithText("Mine").assertIsNotSelected()
        onNodeWithText("Everyone").assertIsNotSelected()
    }
}
