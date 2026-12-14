package com.orbit.app.core.designsystem.component

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.v2.runComposeUiTest
import com.orbit.app.core.designsystem.ComposeTest
import com.orbit.app.core.designsystem.theme.OrbitTheme
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class OrbitDayLabelTest : ComposeTest() {
    @Test
    fun isAHeadingScreenReadersCanJumpTo() = runComposeUiTest {
        setContent { OrbitTheme { OrbitDayLabel("Today") } }

        onNode(hasText("Today") and isHeading()).assertIsDisplayed()
    }
}
