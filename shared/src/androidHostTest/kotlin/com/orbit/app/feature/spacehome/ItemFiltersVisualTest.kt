package com.orbit.app.feature.spacehome

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.Role as SemanticsRole
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import com.orbit.app.core.designsystem.ComposeTest
import com.orbit.app.core.designsystem.theme.OrbitTheme
import com.orbit.app.domain.model.Assignment
import com.orbit.app.domain.model.Checklist
import com.orbit.app.domain.model.ChecklistEntry
import com.orbit.app.domain.model.ItemModules
import com.orbit.app.domain.model.Member
import com.orbit.app.domain.model.NewItem
import com.orbit.app.domain.model.Role
import com.orbit.app.domain.model.Schedule
import com.orbit.app.feature.spacehome.ui.SpaceHomeScreen
import com.orbit.app.testing.InMemoryAuthRepository
import com.orbit.app.testing.InMemoryItemRepository
import com.orbit.app.testing.ControlledItemRepository
import com.orbit.app.testing.InMemorySpaceRepository
import com.orbit.app.testing.startTestKoin
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.Test
import kotlin.time.Clock
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import orbit.shared.generated.resources.*
import org.jetbrains.compose.resources.getString
import org.koin.core.context.stopKoin
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.RuntimeEnvironment

/** Native Android rendering on the PC; the PNGs are inspected separately from behavioural assertions. */
@OptIn(ExperimentalTestApi::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w320dp-h800dp-mdpi")
class ItemFiltersVisualTest : ComposeTest() {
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
    @Config(qualifiers = "es-rES-w320dp-h800dp-mdpi")
    fun spanishLightNormal() = verify("es", false, 1f)

    @Test
    @Config(qualifiers = "es-rES-w320dp-h800dp-mdpi")
    fun spanishDarkNormal() = verify("es", true, 1f)

    @Test
    @Config(qualifiers = "ca-rES-w320dp-h800dp-mdpi")
    fun catalanLightNormal() = verify("ca", false, 1f)

    @Test
    @Config(qualifiers = "ca-rES-w320dp-h800dp-mdpi")
    fun catalanDarkNormal() = verify("ca", true, 1f)

    private fun verify(language: String, dark: Boolean, scale: Float) {
        expectedScale = scale
        RuntimeEnvironment.setFontScale(scale)
        runComposeUiTest {
            assertEquals(language, java.util.Locale.getDefault().language)
            val auth = InMemoryAuthRepository()
            val spaces = InMemorySpaceRepository(auth)
            val items = InMemoryItemRepository(auth)
            val today = Clock.System.todayIn(TimeZone.currentSystemDefault())
            runBlocking {
                auth.register("ana", "secret", "Valerio Bianchi")
                val id = spaces.createSpace("Flat", 0)
                spaces.addMember(id, Member("bea", "Alessandra Maria Rossi", null, Role.MEMBER))
                items.create(
                    id,
                    NewItem(
                        "Shopping list",
                        modules = ItemModules(
                            schedule = Schedule(today),
                            assignment = Assignment.ToMembers(setOf("ana")),
                            checklist = Checklist(listOf(ChecklistEntry("milk", "Milk")))
                        )
                    )
                )
                items.create(
                    id,
                    NewItem(
                        "Weekly cleaning",
                        modules = ItemModules(
                            schedule = Schedule(today),
                            assignment = Assignment.Rotation(listOf("ana", "bea"), "bea")
                        )
                    )
                )
            }
            val controlled = ControlledItemRepository(items)
            startTestKoin(auth, spaces, controlled)
            fun label(resource: org.jetbrains.compose.resources.StringResource) = runBlocking { getString(resource) }
            val mine = label(Res.string.filter_mine)
            val chores = label(Res.string.filter_chores)
            val bills = label(Res.string.filter_bills)
            val lists = label(Res.string.filter_lists)
            val done = label(Res.string.items_filters_done)
            fun person(value: String) = runBlocking { getString(Res.string.items_filter_person_value, value) }
            fun kind(value: String) = runBlocking { getString(Res.string.items_filter_kind_value, value) }
            val name = "$language-${if (dark) "dark" else "light"}-${(scale * 100).toInt()}"
            setContent { OrbitTheme(darkTheme = dark) { SpaceHomeScreen("space-1", {}, {}, {}, {}, {}, {}) } }
            fun tab(text: String) =
                onNode(hasText(text) and SemanticsMatcher.expectValue(SemanticsProperties.Role, SemanticsRole.Tab))

            fun calendarFilters(count: Int) =
                onNode(hasText(if (count == 0) label(Res.string.items_filters) else runBlocking {
                    getString(
                        Res.string.items_filters_active,
                        count
                    )
                }) and isSelectable())
            calendarFilters(0).performScrollTo().assertIsNotSelected()
            save("$name-calendar-bar")
            if (scale == 1f) {
                val month = onNodeWithText(label(Res.string.calendar_view_month)).fetchSemanticsNode().boundsInRoot
                val filters = calendarFilters(0).fetchSemanticsNode().boundsInRoot
                assertTrue(
                    kotlin.math.abs(month.top - filters.top) <= 1f,
                    "Month/List and Filters share one row at normal text size"
                )
            }
            calendarFilters(0).performScrollTo().performClick()
            readable(mine, dialog = true)
            readable(chores, dialog = true)
            readable(bills, dialog = true)
            onNodeWithText(mine).performScrollTo().performClick().assertIsSelected()
            save("$name-calendar-sheet", dialog = true)
            onNodeWithText(done).performScrollTo().performClick()
            calendarFilters(1).performScrollTo().assertIsSelected()
            if (scale == 1f) {
                val month = onNodeWithText(label(Res.string.calendar_view_month)).fetchSemanticsNode().boundsInRoot
                assertTrue(kotlin.math.abs(month.top - calendarFilters(1).fetchSemanticsNode().boundsInRoot.top) <= 1f)
            }
            save("$name-calendar-active")
            onNodeWithText("Shopping list").performScrollTo().assertIsDisplayed()
            aboveAddButton("Shopping list")
            save("$name-calendar-day")
            calendarFilters(1).performScrollTo().performClick()
            readable("Alessandra Maria Rossi", dialog = true)
            onNode(hasContentDescription("Alessandra Maria Rossi") and isToggleable()).performScrollTo().performClick()
            onNodeWithText(chores).performScrollTo().performClick()
            onNodeWithText(done).performScrollTo().performClick()
            onNodeWithText("Weekly cleaning").performScrollTo().assertIsDisplayed()
            aboveAddButton("Weekly cleaning")
            save("$name-calendar-chore")
            calendarFilters(2).performScrollTo().performClick()
            onNodeWithText(bills).performScrollTo().performClick()
            onNodeWithText(done).performScrollTo().performClick()
            aboveAddButton(label(Res.string.calendar_day_empty_body))
            save("$name-calendar-empty")
            tab(label(Res.string.space_tab_tasks)).performClick()
            val all = label(Res.string.filter_all)
            readable(person(all), selectable = true)
            readable(kind(all), selectable = true)
            save("$name-tasks-bar")
            onNodeWithText(person(all)).performScrollTo().performClick()
            onNodeWithText(mine).performScrollTo().performClick()
            onNodeWithText(kind(all)).performScrollTo().performClick()
            onNodeWithText(lists).performScrollTo().performClick()
            onNodeWithText(person(mine)).performScrollTo().assertIsSelected()
            onNodeWithText(kind(lists)).performScrollTo().assertIsSelected()
            save("$name-tasks-active")
            aboveAddButton("Shopping list")
            onNodeWithText(person(mine)).performScrollTo().performClick()
            readable("Alessandra Maria Rossi", dialog = true)
            save("$name-tasks-member", dialog = true)
            onNode(hasContentDescription("Alessandra Maria Rossi") and isToggleable()).performScrollTo().performClick()
            readable(person("Alessandra Maria Rossi"), selectable = true)
            aboveAddButton(label(Res.string.space_items_empty_body))
            save("$name-tasks-empty")
            tab(label(Res.string.space_tab_calendar)).performClick()
            controlled.beforeRead = { error("Calendar unavailable") }
            val nextMonth = onNodeWithContentDescription(label(Res.string.calendar_next_month))
            aboveAddButton(nextMonth)
            nextMonth.performClick()
            readable(label(Res.string.retry))
            aboveAddButton(label(Res.string.retry))
            save("$name-calendar-error")
        }
    }

    /** A filter must not leave the result reachable only underneath the floating add action. */
    private fun ComposeUiTest.aboveAddButton(text: String) {
        aboveAddButton(onNodeWithText(text))
    }

    private fun ComposeUiTest.aboveAddButton(target: SemanticsNodeInteraction) {
        val add = runBlocking { getString(Res.string.space_new_item) }
        val button = onNodeWithContentDescription(add).fetchSemanticsNode().boundsInRoot
        target.performScrollTo()
        val overlap = target.fetchSemanticsNode().boundsInRoot.bottom - button.top
        if (overlap >= 0f) {
            onNode(hasScrollAction()).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, overlap + 1f) }
        }
        assertTrue(
            target.fetchSemanticsNode().boundsInRoot.bottom <= button.top,
            "The add action must not hide the target after scrolling"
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
        val directory = File("build/issue-107-compact-visuals").apply { mkdirs() }
        val node = if (dialog) onNode(isDialog()) else onRoot()
        File(directory, "$name.png").outputStream().use {
            assertTrue(node.captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it))
        }
    }
}
