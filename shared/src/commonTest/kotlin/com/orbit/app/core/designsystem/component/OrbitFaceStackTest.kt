package com.orbit.app.core.designsystem.component

import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.orbit.app.core.designsystem.ComposeTest
import com.orbit.app.core.designsystem.theme.OrbitShape
import com.orbit.app.core.designsystem.theme.OrbitTheme
import com.orbit.app.testing.hasClickLabel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class OrbitFaceStackTest : ComposeTest() {
    private fun face(name: String) = OrbitFace(name, name, name.take(1), Color.Cyan, OrbitShape.Cookie)

    @Test
    fun showsFourFacesAndCountsTheRest() = runComposeUiTest {
        setContent { OrbitTheme { OrbitFaceStack(listOf("Ana", "Ben", "Cy", "Di", "Ed", "Flo").map(::face)) } }

        onNodeWithContentDescription("Di", useUnmergedTree = true).assertExists()
        onNodeWithContentDescription("Ed", useUnmergedTree = true).assertDoesNotExist()
        onNodeWithText("+2", useUnmergedTree = true).assertExists()
    }

    @Test
    fun inLittleRoomItKeepsOneFaceAndCountsTheRest() = runComposeUiTest {
        setContent {
            OrbitTheme { OrbitFaceStack(listOf("Ana", "Ben", "Cy", "Di", "Ed", "Flo").map(::face), Modifier.width(60.dp)) }
        }

        onNodeWithContentDescription("Ana", useUnmergedTree = true).assertExists()
        onNodeWithContentDescription("Ben", useUnmergedTree = true).assertDoesNotExist()
        onNodeWithText("+5", useUnmergedTree = true).assertExists()
    }

    @Test
    fun aRowsTitleComesBeforeItsFaces() = runComposeUiTest {
        val title = "Take the recycling, the glass and all the old cardboard boxes down to the street before Friday"
        setContent {
            OrbitTheme {
                OrbitTaskRow(
                    title, checked = false, onCheckedChange = {}, checkDescription = "Done", onClick = {},
                    modifier = Modifier.width(280.dp),
                    faces = listOf("Ana", "Ben", "Cy", "Di", "Ed", "Flo").map(::face),
                )
            }
        }

        val words = onNodeWithText(title, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val first = onNodeWithContentDescription("Ana", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue(words.right <= first.left)
        onNodeWithText("+", substring = true, useUnmergedTree = true).assertExists()
    }

    @Test
    fun fourOrFewerHaveNoCount() = runComposeUiTest {
        setContent { OrbitTheme { OrbitFaceStack(listOf("Ana", "Ben").map(::face)) } }

        onNodeWithText("+", substring = true, useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun withAClickTheStackIsOneButton() = runComposeUiTest {
        var clicks = 0
        setContent {
            OrbitTheme { OrbitFaceStack(listOf(face("Ana")), onClick = { clicks++ }, clickLabel = "Space settings") }
        }

        onNode(hasClickLabel("Space settings")).performClick()

        assertEquals(1, clicks)
    }
}
