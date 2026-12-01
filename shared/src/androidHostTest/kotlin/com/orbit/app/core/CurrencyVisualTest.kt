package com.orbit.app.core

import android.graphics.Bitmap
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import com.orbit.app.core.designsystem.ComposeTest
import com.orbit.app.core.designsystem.component.*
import com.orbit.app.core.designsystem.theme.OrbitTheme
import com.orbit.app.domain.model.SpaceCurrency
import orbit.shared.generated.resources.*
import org.jetbrains.compose.resources.stringResource
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.test.*

/** Actual Android rendering of every supported currency, not mock images or floating-point approximations. */
@OptIn(ExperimentalTestApi::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CurrencyVisualTest : ComposeTest() {
    @AfterTest
    fun resetScale() = RuntimeEnvironment.setFontScale(1f)

    @Test
    @Config(qualifiers = "en-rGB-w320dp-h800dp-mdpi")
    fun enLightNormal() = verify("en", false, 1.0f)

    @Test
    @Config(qualifiers = "en-rGB-w320dp-h800dp-mdpi")
    fun enLightLarge() = verify("en", false, 1.5f)

    @Test
    @Config(qualifiers = "en-rGB-w320dp-h800dp-mdpi")
    fun enDarkNormal() = verify("en", true, 1.0f)

    @Test
    @Config(qualifiers = "en-rGB-w320dp-h800dp-mdpi")
    fun enDarkLarge() = verify("en", true, 1.5f)

    @Test
    @Config(qualifiers = "es-rES-w320dp-h800dp-mdpi")
    fun esLightNormal() = verify("es", false, 1.0f)

    @Test
    @Config(qualifiers = "es-rES-w320dp-h800dp-mdpi")
    fun esLightLarge() = verify("es", false, 1.5f)

    @Test
    @Config(qualifiers = "es-rES-w320dp-h800dp-mdpi")
    fun esDarkNormal() = verify("es", true, 1.0f)

    @Test
    @Config(qualifiers = "es-rES-w320dp-h800dp-mdpi")
    fun esDarkLarge() = verify("es", true, 1.5f)

    @Test
    @Config(qualifiers = "ca-rES-w320dp-h800dp-mdpi")
    fun caLightNormal() = verify("ca", false, 1.0f)

    @Test
    @Config(qualifiers = "ca-rES-w320dp-h800dp-mdpi")
    fun caLightLarge() = verify("ca", false, 1.5f)

    @Test
    @Config(qualifiers = "ca-rES-w320dp-h800dp-mdpi")
    fun caDarkNormal() = verify("ca", true, 1.0f)

    @Test
    @Config(qualifiers = "ca-rES-w320dp-h800dp-mdpi")
    fun caDarkLarge() = verify("ca", true, 1.5f)

    @Test
    @Config(qualifiers = "it-rIT-w320dp-h800dp-mdpi")
    fun itLightNormal() = verify("it", false, 1.0f)

    @Test
    @Config(qualifiers = "it-rIT-w320dp-h800dp-mdpi")
    fun itLightLarge() = verify("it", false, 1.5f)

    @Test
    @Config(qualifiers = "it-rIT-w320dp-h800dp-mdpi")
    fun itDarkNormal() = verify("it", true, 1.0f)

    @Test
    @Config(qualifiers = "it-rIT-w320dp-h800dp-mdpi")
    fun itDarkLarge() = verify("it", true, 1.5f)

    private fun verify(language: String, dark: Boolean, scale: Float) = runComposeUiTest {
        RuntimeEnvironment.setFontScale(scale)
        val selected = mutableStateOf(SpaceCurrency.EUR)
        setContent {
            OrbitTheme(darkTheme = dark) {
                val currency = selected.value
                val amount = 1234L * currency.factor + if (currency.decimals == 0) 0 else 1
                val formatted = formatMoney(amount, currency)
                OrbitScreen(topBar = { OrbitTopBar(stringResource(Res.string.space_currency)) }, scrollable = true) {
                    OrbitMoneyField(
                        value = moneyInput(amount, deviceMoneyLocale(), currency.decimals), onValueChange = {},
                        label = stringResource(Res.string.space_currency), placeholder = "0", prefix = currency.code,
                        modifier = Modifier.fillMaxWidth().testTag("currency-field")
                    )
                    OrbitGroup(listOf(currency), key = { it.code }, modifier = Modifier.fillMaxWidth()) {
                        OrbitAmountRow(
                            currency.code,
                            currencyName(currency),
                            formatted,
                            Modifier.fillMaxWidth().testTag("currency-row"),
                            sign = OrbitAmountSign.Minus
                        )
                    }
                    OrbitGroup(listOf(currency), key = { it.code }, modifier = Modifier.fillMaxWidth()) {
                        OrbitAmountRow(
                            currency.code,
                            currencyName(currency),
                            formatted,
                            Modifier.fillMaxWidth().testTag("currency-ledger")
                        )
                    }
                }
            }
        }
        val directory =
            File("build/issue-111-visuals/$language-${if (dark) "dark" else "light"}-$scale").apply { mkdirs() }
        for (currency in SpaceCurrency.all) {
            runOnIdle { selected.value = currency }
            waitForIdle()
            for (tag in listOf("currency-row", "currency-ledger")) {
                onNodeWithTag(tag).performScrollTo().assertIsDisplayed()
                val texts = onAllNodes(
                    hasAnyAncestor(hasTestTag(tag)) and hasText("", substring = true),
                    useUnmergedTree = true
                )
                for (i in texts.fetchSemanticsNodes().indices) {
                    val layouts = mutableListOf<TextLayoutResult>()
                    texts[i].performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
                    for (layout in layouts) {
                        assertEquals(scale, layout.layoutInput.density.fontScale)
                        for (line in 0 until layout.lineCount) assertFalse(
                            layout.isLineEllipsized(line),
                            "$language ${currency.code}: truncated text"
                        )
                        for (line in 0 until layout.lineCount) {
                            assertTrue(layout.getLineLeft(line) >= -1f)
                            assertTrue(
                                layout.getLineRight(line) <= layout.size.width + 1f,
                                "$language ${currency.code}: glyph width overflow"
                            )
                        }
                        assertTrue(layout.getLineBottom(layout.lineCount - 1) <= layout.size.height + 1f)
                    }
                }
            }
            onNodeWithTag("currency-field").performScrollTo()
            File(directory, "${currency.code}.png").outputStream().use {
                assertTrue(onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it))
            }
        }
    }
}
