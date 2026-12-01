package com.orbit.app.core.designsystem.component

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import com.orbit.app.core.designsystem.ComposeTest
import com.orbit.app.core.designsystem.theme.OrbitTheme
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class OrbitSearchSheetTest : ComposeTest() {
    @Test
    fun searchesAndPicksByKey() = runComposeUiTest {
        var query = ""
        var picked: String? = null
        setContent {
            OrbitTheme {
                OrbitSearchSheet(
                    title = "Currency",
                    closeDescription = "Close",
                    onDismiss = {},
                    query = "",
                    onQueryChange = { query = it },
                    searchPlaceholder = "Search",
                    choices = listOf("EUR" to "EUR · Euro", "USD" to "USD · US Dollar"),
                    selected = "EUR",
                    onSelect = { picked = it },
                    note = "Nothing is converted",
                    error = "Could not save",
                )
            }
        }
        onNodeWithText("Nothing is converted").assertIsDisplayed()
        onNodeWithText("Could not save").assertIsDisplayed()
        onNode(hasSetTextAction()).performTextInput("us")
        onNodeWithText("USD · US Dollar").performClick()

        assertEquals("us", query)
        assertEquals("USD", picked)
    }
}
