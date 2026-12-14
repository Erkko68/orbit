package com.orbit.app.core.designsystem.component

import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.orbit.app.core.designsystem.ComposeTest
import com.orbit.app.core.designsystem.theme.OrbitShape
import com.orbit.app.core.designsystem.theme.OrbitTheme
import orbit.shared.generated.resources.Res
import orbit.shared.generated.resources.ic_delete
import orbit.shared.generated.resources.ic_edit
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class OrbitActionGroupTest : ComposeTest() {
    @Test
    fun showsEveryActionAndATapRunsOnlyThatOne() = runComposeUiTest {
        val done = mutableListOf<String>()
        val actions = listOf(
            OrbitAction("Rename", "Change the name", Res.drawable.ic_edit, OrbitShape.Cookie, { done += "rename" }),
            OrbitAction("Delete", "For everyone", Res.drawable.ic_delete, OrbitShape.Burst, { done += "delete" }, danger = true),
        )
        setContent { OrbitTheme { OrbitActionGroup(actions, Modifier.width(360.dp)) } }

        onNodeWithText("Rename").assertIsDisplayed()
        onNodeWithText("For everyone").assertIsDisplayed()
        onNodeWithText("Delete").performClick()

        assertEquals(listOf("delete"), done)
    }
}
