package com.orbit.app.core.designsystem.component

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import com.orbit.app.core.designsystem.ComposeTest
import com.orbit.app.core.designsystem.theme.OrbitTheme
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class OrbitAgendaRowTest : ComposeTest() {
    @Test
    fun theWholeRowIsOneTargetThatOpensTheItem() = runComposeUiTest {
        var opened = 0
        setContent {
            OrbitTheme { OrbitAgendaRow("10:00", "Bins out", { opened++ }, label = "2/5", doneDescription = "Done") }
        }

        // Nothing on the row completes it: one target, which opens.
        onAllNodes(hasClickAction()).assertCountEquals(1)
        onNodeWithText("10:00", substring = true).assertIsDisplayed()
        onNodeWithText("Bins out", substring = true).performClick()

        assertEquals(1, opened)
    }

    @Test
    fun aDoneRowShowsATickInPlaceOfTheTime() = runComposeUiTest {
        setContent { OrbitTheme { OrbitAgendaRow("10:00", "Bins out", {}, done = true, doneDescription = "Done") } }

        onNodeWithContentDescription("Done", substring = true).assertIsDisplayed()
        onNodeWithText("10:00", substring = true).assertDoesNotExist()
    }
}
