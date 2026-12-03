package com.orbit.app.core.designsystem.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import com.orbit.app.core.designsystem.ComposeTest
import com.orbit.app.core.designsystem.theme.OrbitTheme
import orbit.shared.generated.resources.Res
import orbit.shared.generated.resources.ic_download
import org.robolectric.annotation.GraphicsMode
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OrbitActionRowTest : ComposeTest() {
    @Test
    fun exportLabelsWrapInsteadOfLosingTheirMeaningOnNarrowRows() = runComposeUiTest {
        val title = "Esporta i miei dati personali"
        val supporting = "Scegli cosa includere in un file JSON da condividere."
        setContent {
            OrbitTheme {
                OrbitScreen(scrollable = true) {
                    Box(Modifier.width(240.dp)) {
                        OrbitActionRow(title, Res.drawable.ic_download, {}, supporting = supporting, wrapText = true)
                    }
                }
            }
        }
        for (text in listOf(title, supporting)) {
            val layouts = mutableListOf<TextLayoutResult>()
            onNodeWithText(text).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            assertTrue(layouts.single().lineCount > 1)
            assertFalse(layouts.single().hasVisualOverflow)
        }
    }
}
