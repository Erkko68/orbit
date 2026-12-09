package com.orbit.app.feature.spacehome.expenses

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.Role as SemanticsRole
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import com.orbit.app.core.designsystem.ComposeTest
import com.orbit.app.core.designsystem.theme.OrbitTheme
import com.orbit.app.domain.model.Member
import com.orbit.app.domain.model.NewExpense
import com.orbit.app.domain.model.Role
import com.orbit.app.testing.InMemoryAuthRepository
import com.orbit.app.testing.InMemoryExpenseRepository
import com.orbit.app.testing.InMemorySpaceRepository
import com.orbit.app.testing.startTestKoin
import com.orbit.app.feature.spacehome.ui.SpaceHomeScreen
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import orbit.shared.generated.resources.*
import org.jetbrains.compose.resources.getString
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.RuntimeEnvironment
import org.koin.core.context.stopKoin
import java.io.File
import kotlin.test.Test
import kotlin.test.AfterTest
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Clock

/** Native Android rendering on the PC; the PNGs are inspected separately from behavioural assertions. */
@OptIn(ExperimentalTestApi::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w320dp-h800dp-mdpi")
class SpaceExpenseFiltersVisualTest : ComposeTest() {
    private var expectedScale = 1f

    @AfterTest
    fun stopDi() {
        stopKoin()
        RuntimeEnvironment.setFontScale(1f)
    }

    @Test
    @Config(qualifiers = "en-rGB-w320dp-h800dp-mdpi")
    fun englishLightNormal() = verify("en", false, 1f)

    @Test
    @Config(qualifiers = "en-rGB-w320dp-h800dp-mdpi")
    fun englishLightLarge() = verify("en", false, 1.5f)

    @Test
    @Config(qualifiers = "en-rGB-w320dp-h800dp-mdpi")
    fun englishDarkNormal() = verify("en", true, 1f)

    @Test
    @Config(qualifiers = "en-rGB-w320dp-h800dp-mdpi")
    fun englishDarkLarge() = verify("en", true, 1.5f)

    @Test
    @Config(qualifiers = "it-rIT-w320dp-h800dp-mdpi")
    fun italianLightNormal() = verify("it", false, 1f)

    @Test
    @Config(qualifiers = "it-rIT-w320dp-h800dp-mdpi")
    fun italianLightLarge() = verify("it", false, 1.5f)

    @Test
    @Config(qualifiers = "it-rIT-w320dp-h800dp-mdpi")
    fun italianDarkNormal() = verify("it", true, 1f)

    @Test
    @Config(qualifiers = "it-rIT-w320dp-h800dp-mdpi")
    fun italianDarkLarge() = verify("it", true, 1.5f)

    @Test
    @Config(qualifiers = "it-rIT-w320dp-h800dp-mdpi")
    fun italianLightLargest() = verify("it", false, 2f)

    @Test
    @Config(qualifiers = "it-rIT-w320dp-h800dp-mdpi")
    fun italianDarkLargest() = verify("it", true, 2f)

    @Test
    @Config(qualifiers = "es-rES-w320dp-h800dp-mdpi")
    fun spanishLightNormal() = verify("es", false, 1f)

    @Test
    @Config(qualifiers = "es-rES-w320dp-h800dp-mdpi")
    fun spanishLightLarge() = verify("es", false, 1.5f)

    @Test
    @Config(qualifiers = "es-rES-w320dp-h800dp-mdpi")
    fun spanishDarkNormal() = verify("es", true, 1f)

    @Test
    @Config(qualifiers = "es-rES-w320dp-h800dp-mdpi")
    fun spanishDarkLarge() = verify("es", true, 1.5f)

    @Test
    @Config(qualifiers = "ca-rES-w320dp-h800dp-mdpi")
    fun catalanLightNormal() = verify("ca", false, 1f)

    @Test
    @Config(qualifiers = "ca-rES-w320dp-h800dp-mdpi")
    fun catalanLightLarge() = verify("ca", false, 1.5f)

    @Test
    @Config(qualifiers = "ca-rES-w320dp-h800dp-mdpi")
    fun catalanDarkNormal() = verify("ca", true, 1f)

    @Test
    @Config(qualifiers = "ca-rES-w320dp-h800dp-mdpi")
    fun catalanDarkLarge() = verify("ca", true, 1.5f)

    private fun verify(language: String, dark: Boolean, scale: Float) {
        expectedScale = scale
        RuntimeEnvironment.setFontScale(scale)
        runComposeUiTest {
            assertEquals(language, java.util.Locale.getDefault().language)
            val auth = InMemoryAuthRepository()
            val spaces = InMemorySpaceRepository(auth)
            val ledger = InMemoryExpenseRepository(auth)
            val today = Clock.System.todayIn(TimeZone.currentSystemDefault())
            runBlocking {
                auth.register("ana", "secret", "Valerio Bianchi")
                spaces.createSpace("Flat", 0)
                spaces.addMember("space-1", Member("bea", "Alessandra Maria Rossi", null, Role.MEMBER))
                ledger.add(
                    "space-1",
                    NewExpense("Spesa supermercato", "ana", mapOf("ana" to 1000L, "bea" to 1000L), today)
                )
            }
            startTestKoin(auth, spaces, expenses = ledger)
            val expenses = runBlocking { getString(Res.string.space_tab_expenses) }
            val mine = runBlocking { getString(Res.string.filter_mine) }
            val filters = runBlocking { getString(Res.string.items_filters) }
            val filtersOne = runBlocking { getString(Res.string.items_filters_active, 1) }
            val done = runBlocking { getString(Res.string.items_filters_done) }
            val balances = runBlocking { getString(Res.string.expenses_balances) }
            val allKinds = runBlocking { getString(Res.string.expenses_filter_all_kinds) }
            val previous = runBlocking { getString(Res.string.calendar_previous_month) }
            val empty = runBlocking { getString(Res.string.expenses_filters_empty) }
            val label = "$language-${if (dark) "dark" else "light"}-${(scale * 100).toInt()}"
            setContent {
                OrbitTheme(darkTheme = dark) {
                    SpaceHomeScreen("space-1", {}, {}, {}, {}, {}, {})
                }
            }
            onNode(
                hasText(expenses) and SemanticsMatcher.expectValue(
                    SemanticsProperties.Role,
                    SemanticsRole.Tab
                )
            ).performClick()
            save("$label-initial")
            onNodeWithText("Spesa supermercato").performScrollTo().assertIsDisplayed()
            aboveAddButton("Spesa supermercato")
            save("$label-ledger")
            onNodeWithContentDescription(filters).performScrollTo().performClick()
            readable(mine, dialog = true)
            readable(allKinds, dialog = true)
            onNode(hasText(mine) and hasAnyAncestor(isDialog())).performScrollTo().performClick().assertIsSelected()
            save("$label-member", dialog = true)
            readable("Alessandra Maria Rossi", dialog = true)
            onNode(hasContentDescription("Alessandra Maria Rossi") and isToggleable()).performScrollTo().performClick()
            onNodeWithText(done).performScrollTo().performClick()
            onNodeWithContentDescription(filtersOne).performScrollTo().assertIsDisplayed()
            onNodeWithContentDescription(previous).performScrollTo().performClick()
            readable(empty)
            aboveAddButton(empty)
            save("$label-empty")
            onNode(hasText(balances) and isSelectable()).performScrollTo().performClick().assertIsSelected()
            save("$label-balances")
            readable("Alessandra Maria Rossi")
        }
    }

    /** The floating add action may cover content during a scroll, but it must be possible to clear it. */
    private fun ComposeUiTest.aboveAddButton(text: String) {
        val add = runBlocking { getString(Res.string.expense_add) }
        val button = onNode(hasClickAction() and hasContentDescription(add)).fetchSemanticsNode().boundsInRoot
        val target = onNodeWithText(text)
        val overlap = target.fetchSemanticsNode().boundsInRoot.bottom - button.top
        if (overlap >= 0f) {
            onNode(hasScrollAction()).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, overlap + 1f) }
        }
        assertTrue(
            target.fetchSemanticsNode().boundsInRoot.bottom <= button.top,
            "The add action must not hide $text after scrolling"
        )
    }

    private fun ComposeUiTest.readable(text: String, selectable: Boolean = false, dialog: Boolean = false) {
        val scope = when {
            dialog -> hasAnyAncestor(isDialog())
            selectable -> isSelectable()
            else -> hasText(text)
        }
        val matcher = hasText(text) and scope
        onNode(matcher).performScrollTo().assertIsDisplayed()
        val layouts = mutableListOf<TextLayoutResult>()
        val textScope = if (selectable) hasAnyAncestor(isSelectable()) else scope
        onNode(hasText(text) and textScope, useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val layout = layouts.single()
        assertEquals(
            expectedScale,
            layout.layoutInput.density.fontScale,
            "Verify the actual font scale, including the dialog"
        )
        // Native paragraphs can reserve more width than their visible glyphs: verify the glyph bounds.
        for (line in 0 until layout.lineCount) {
            assertFalse(layout.isLineEllipsized(line), "$text must remain readable")
            assertTrue(layout.getLineLeft(line) >= -1f)
            assertTrue(layout.getLineRight(line) <= layout.size.width + 1f)
            assertTrue(layout.getLineBottom(line) <= layout.size.height + 1f)
        }
    }

    private fun ComposeUiTest.save(name: String, dialog: Boolean = false) {
        val directory = File("build/issue-333-visuals").apply { mkdirs() }
        val node = if (dialog) onNode(isDialog()) else onRoot()
        File(directory, "$name.png").outputStream().use {
            assertTrue(node.captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it))
        }
    }
}
