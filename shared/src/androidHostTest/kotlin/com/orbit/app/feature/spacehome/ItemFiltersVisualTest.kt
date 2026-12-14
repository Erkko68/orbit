package com.orbit.app.feature.spacehome

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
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
import com.orbit.app.testing.ControlledItemRepository
import com.orbit.app.testing.InMemoryAuthRepository
import com.orbit.app.testing.InMemoryItemRepository
import com.orbit.app.testing.InMemorySpaceRepository
import com.orbit.app.testing.startTestKoin
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import orbit.shared.generated.resources.Res
import orbit.shared.generated.resources.completed_title
import orbit.shared.generated.resources.filter_bills
import orbit.shared.generated.resources.filter_chores
import orbit.shared.generated.resources.filter_mine
import orbit.shared.generated.resources.item_complete
import orbit.shared.generated.resources.item_details
import orbit.shared.generated.resources.item_open_list
import orbit.shared.generated.resources.items_filtered_empty
import orbit.shared.generated.resources.items_filters
import orbit.shared.generated.resources.items_filters_active
import orbit.shared.generated.resources.items_filters_done
import orbit.shared.generated.resources.space_add_on_day
import orbit.shared.generated.resources.space_new_task
import orbit.shared.generated.resources.tasks_show_calendar
import org.jetbrains.compose.resources.getString
import org.koin.core.context.stopKoin
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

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
                        description = "For the weekend",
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
            val done = label(Res.string.items_filters_done)
            val name = "$language-${if (dark) "dark" else "light"}-${(scale * 100).toInt()}"
            setContent { OrbitTheme(darkTheme = dark) { SpaceHomeScreen("space-1", {}, {}, {}, {}, {}, {}) } }
            fun filters(count: Int) =
                onNodeWithContentDescription(if (count == 0) label(Res.string.items_filters) else runBlocking {
                    getString(Res.string.items_filters_active, count)
                })
            save("$name-tasks")
            // The buttons over the list share one row.
            val calendar = onNodeWithContentDescription(label(Res.string.tasks_show_calendar))
            val rows = listOf(calendar, filters(0), onNodeWithContentDescription(label(Res.string.completed_title)))
                .map { it.fetchSemanticsNode().boundsInRoot.center.y }
            assertTrue(rows.max() - rows.min() <= 1f)
            onNodeWithText("Shopping list").performClick()
            readable(label(Res.string.item_open_list))
            save("$name-tasks-open")
            onNodeWithText("Weekly cleaning").performScrollTo().performClick()
            readable(label(Res.string.item_complete))
            readable(label(Res.string.item_details))
            save("$name-tasks-open-chore")

            filters(0).performScrollTo().performClick()
            readable(mine, dialog = true)
            readable(chores, dialog = true)
            readable(bills, dialog = true)
            onNodeWithText(mine).performScrollTo().performClick().assertIsSelected()
            save("$name-sheet", dialog = true)
            onNodeWithText(done).performScrollTo().performClick()
            filters(1).assertIsDisplayed()
            onNodeWithText("Weekly cleaning").assertDoesNotExist()

            // The calendar keeps the filters.
            onNodeWithContentDescription(label(Res.string.tasks_show_calendar)).performClick()
            filters(1).assertIsDisplayed()
            aboveAddButton("Shopping list")
            save("$name-calendar")
            onNodeWithText("Weekly cleaning").assertDoesNotExist()
            onNode(hasScrollToNodeAction()).performScrollToNode(hasContentDescription(runBlocking { getString(Res.string.items_filters_active, 1) }))
            filters(1).performClick()
            onNodeWithText(bills).performScrollTo().performClick()
            onNodeWithText(done).performScrollTo().performClick()
            aboveAddButton(label(Res.string.items_filtered_empty))
            save("$name-calendar-empty")
        }
    }

    /** A filter must not leave the result reachable only underneath the floating add action. */
    private fun ComposeUiTest.aboveAddButton(text: String) {
        onNode(hasScrollToNodeAction()).performScrollToNode(hasText(text))
        val target = onNodeWithText(text)
        val addOn = runBlocking { getString(Res.string.space_add_on_day, "") }
        val newTask = runBlocking { getString(Res.string.space_new_task) }
        val button = onNode(hasClickAction() and (hasContentDescription(addOn, substring = true) or hasContentDescription(newTask)))
            .fetchSemanticsNode().boundsInRoot
        val overlap = target.fetchSemanticsNode().boundsInRoot.bottom - button.top
        if (overlap >= 0f) {
            onNode(hasScrollAction()).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, overlap + 1f) }
        }
        assertTrue(
            target.fetchSemanticsNode().boundsInRoot.bottom <= button.top,
            "The add action must not hide the target after scrolling"
        )
    }

    private fun ComposeUiTest.readable(text: String, dialog: Boolean = false) {
        val scope = if (dialog) hasAnyAncestor(isDialog()) else hasText(text)
        val matcher = hasText(text) and scope
        onNode(matcher).performScrollTo().assertIsDisplayed()
        val layouts = mutableListOf<TextLayoutResult>()
        onNode(hasText(text) and scope, useUnmergedTree = true)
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
        val directory = File("build/issue-385-visuals/tasks").apply { mkdirs() }
        val node = if (dialog) onNode(isDialog()) else onRoot()
        File(directory, "$name.png").outputStream().use {
            assertTrue(node.captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it))
        }
    }
}
