package com.orbit.app.core.designsystem.component

import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.orbit.app.core.designsystem.ComposeTest
import com.orbit.app.core.designsystem.theme.OrbitShape
import com.orbit.app.core.designsystem.theme.OrbitTheme
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class OrbitMemberRowTest : ComposeTest() {
    private val ana = OrbitFace("ana", "Ana", "A", Color.Blue, OrbitShape.Circle, null)

    @Test
    fun theCheckSaysWhetherTheyArePickedAndTheRowAndTheCheckBothPick() = runComposeUiTest {
        var checked by mutableStateOf(false)
        setContent {
            OrbitTheme {
                OrbitGroup(listOf(ana), key = { it.id }, Modifier.width(360.dp)) {
                    OrbitMemberRow(it, checked, { checked = !checked })
                }
            }
        }
        onNodeWithContentDescription("Ana").assertIsOff().performClick()
        onNodeWithContentDescription("Ana").assertIsOn()
        onNodeWithText("Ana").performClick()
        onNodeWithContentDescription("Ana").assertIsOff()
    }
}
