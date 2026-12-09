package com.orbit.app.core.designsystem.component

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertTouchHeightIsEqualTo
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.orbit.app.core.designsystem.ComposeTest
import com.orbit.app.core.designsystem.theme.OrbitTheme
import orbit.shared.generated.resources.Res
import orbit.shared.generated.resources.ic_sparkle
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class OrbitAddButtonTest : ComposeTest() {
    @Test
    fun saysWhatItAddsAndAddsInOneTap() = runComposeUiTest {
        var added = 0
        setContent { OrbitTheme { OrbitAddButton("New task", { added++ }) } }

        onNodeWithContentDescription("New task").assertHeightIsAtLeast(56.dp).performClick()

        assertEquals(1, added)
    }

    @Test
    fun theSmallButtonIsTheOtherWayInWithItsOwnTarget() = runComposeUiTest {
        var added = 0
        var other = 0
        setContent {
            OrbitTheme {
                OrbitAddButton(
                    "New task", { added++ },
                    secondaryIcon = Res.drawable.ic_sparkle,
                    secondaryDescription = "Ask the assistant",
                    onSecondary = { other++ },
                )
            }
        }

        onNodeWithContentDescription("Ask the assistant").assertTouchHeightIsEqualTo(48.dp).performClick()

        assertEquals(0, added)
        assertEquals(1, other)
    }

    @Test
    fun withoutASecondWayThereIsNoSmallButton() = runComposeUiTest {
        setContent { OrbitTheme { OrbitAddButton("New space", {}, secondaryDescription = "Other") } }

        onNodeWithContentDescription("Other").assertDoesNotExist()
    }
}
