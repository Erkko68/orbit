package com.orbit.app.core.designsystem.component

import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.v2.runComposeUiTest
import com.orbit.app.core.designsystem.ComposeTest
import com.orbit.app.core.designsystem.theme.OrbitTheme
import kotlin.test.Test
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class OrbitExpandableRowTest : ComposeTest() {
    @Test
    fun showsItsDetailsOnlyWhileOpenAndOffersToOpenAndClose() = runComposeUiTest {
        var open by mutableStateOf(false)
        setContent {
            OrbitTheme {
                OrbitExpandableRow("Bins", open, { open = !open }, label = "18:00", warnings = listOf("Nobody is home")) { Text("The green one") }
            }
        }
        onNode(hasText("Bins") and hasText("18:00") and hasText("Nobody is home")).assertIsDisplayed()
        onNodeWithText("The green one").assertDoesNotExist()

        onNodeWithText("Bins").performSemanticsAction(SemanticsActions.Expand)
        onNodeWithText("The green one").assertIsDisplayed()
        onNodeWithText("Bins").performSemanticsAction(SemanticsActions.Collapse)
        onNodeWithText("The green one").assertDoesNotExist()
        onNodeWithText("Bins").performClick()
        assertTrue(open)
    }
}
