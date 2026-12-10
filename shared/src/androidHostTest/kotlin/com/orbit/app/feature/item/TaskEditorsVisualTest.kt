package com.orbit.app.feature.item

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.lifecycle.ViewModelStore
import com.orbit.app.core.PlanDraft
import com.orbit.app.core.designsystem.ComposeTest
import com.orbit.app.core.designsystem.theme.OrbitTheme
import com.orbit.app.domain.model.*
import com.orbit.app.feature.item.ui.ItemScreen
import com.orbit.app.testing.*
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import kotlinx.datetime.LocalDate
import orbit.shared.generated.resources.*
import org.jetbrains.compose.resources.getString
import org.koin.core.context.stopKoin
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.*
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

/** PC rendering evidence; these tests do not claim delivery on a physical phone or on iOS. */
@OptIn(ExperimentalTestApi::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w320dp-h800dp-mdpi")
class TaskEditorsVisualTest : ComposeTest() {
    private val viewModels = ViewModelStore()

    @AfterTest
    fun tearDown() {
        viewModels.clear()
        stopKoin()
        RuntimeEnvironment.setFontScale(1f)
    }

    @Test
    @Config(qualifiers = "en-rGB-w320dp-h800dp-mdpi")
    fun englishLight() = verify("en", false, 1f)

    @Test
    @Config(qualifiers = "en-rGB-w320dp-h800dp-mdpi")
    fun englishLightLarge() = verify("en", false, 1.5f)

    @Test
    @Config(qualifiers = "en-rGB-w320dp-h800dp-mdpi")
    fun englishDark() = verify("en", true, 1f)

    @Test
    @Config(qualifiers = "en-rGB-w320dp-h800dp-mdpi")
    fun englishDarkLarge() = verify("en", true, 1.5f)

    @Test
    @Config(qualifiers = "it-rIT-w320dp-h800dp-mdpi")
    fun italianLight() = verify("it", false, 1f)

    @Test
    @Config(qualifiers = "it-rIT-w320dp-h800dp-mdpi")
    fun italianLightLarge() = verify("it", false, 1.5f)

    @Test
    @Config(qualifiers = "it-rIT-w320dp-h800dp-mdpi")
    fun italianDark() = verify("it", true, 1f)

    @Test
    @Config(qualifiers = "it-rIT-w320dp-h800dp-mdpi")
    fun italianDarkLarge() = verify("it", true, 1.5f)

    @Test
    @Config(qualifiers = "es-rES-w320dp-h800dp-mdpi")
    fun spanishLight() = verify("es", false, 1f)

    @Test
    @Config(qualifiers = "es-rES-w320dp-h800dp-mdpi")
    fun spanishLightLarge() = verify("es", false, 1.5f)

    @Test
    @Config(qualifiers = "es-rES-w320dp-h800dp-mdpi")
    fun spanishDark() = verify("es", true, 1f)

    @Test
    @Config(qualifiers = "es-rES-w320dp-h800dp-mdpi")
    fun spanishDarkLarge() = verify("es", true, 1.5f)

    @Test
    @Config(qualifiers = "ca-rES-w320dp-h800dp-mdpi")
    fun catalanLight() = verify("ca", false, 1f)

    @Test
    @Config(qualifiers = "ca-rES-w320dp-h800dp-mdpi")
    fun catalanLightLarge() = verify("ca", false, 1.5f)

    @Test
    @Config(qualifiers = "ca-rES-w320dp-h800dp-mdpi")
    fun catalanDark() = verify("ca", true, 1f)

    @Test
    @Config(qualifiers = "ca-rES-w320dp-h800dp-mdpi")
    fun catalanDarkLarge() = verify("ca", true, 1.5f)

    private fun verify(language: String, dark: Boolean, scale: Float) {
        RuntimeEnvironment.setFontScale(scale)
        runComposeUiTest {
            assertEquals(language, java.util.Locale.getDefault().language)
            val auth = InMemoryAuthRepository().apply { runBlocking { signIn("ana", "secret") } }
            val items = InMemoryItemRepository(auth)
            val spaces = FakeSpaceRepository.withMembers("ana" to Role.OWNER, "mika" to Role.MEMBER)
            val id = runBlocking {
                items.create(
                    "space-1", NewItem(
                        "Bins", modules = ItemModules(
                            assignment = Assignment.Rotation(listOf("ana", "mika"), "ana"),
                            schedule = Schedule(LocalDate(2099, 1, 1)), effort = Effort(2),
                            reminder = Reminder(listOf(10.minutes)),
                            checklist = Checklist(listOf(ChecklistEntry("milk", "Milk"))),
                        )
                    )
                )
            }
            val controlled = ControlledItemRepository(items)
            startTestKoin(auth, spaces, controlled)
            val model = ItemViewModel("space-1", id, "", controlled, spaces, auth, PlanDraft())
            viewModels.put("item", model)
            setContent { OrbitTheme(darkTheme = dark) { ItemScreen("space-1", id, {}, viewModel = model) } }
            waitUntil { model.uiState.value.loaded && model.uiState.value.members.isNotEmpty() }
            val name = "$language-${if (dark) "dark" else "light"}-${(scale * 100).toInt()}"
            fun label(resource: org.jetbrains.compose.resources.StringResource) = runBlocking { getString(resource) }
            val saveLabel = label(Res.string.schedule_save)
            val closeLabel = label(Res.string.close)
            fun capture(editor: String, title: String, open: () -> Unit) {
                runOnIdle(open)
                waitForIdle()
                if (editor == "when") {
                    readable(label(Res.string.schedule_how_long), scale, maxLines = 2)
                    readable(label(Res.string.duration_unit_hours), scale, maxLines = 1)
                    readable(label(Res.string.duration_unit_minutes), scale, maxLines = 1)
                    readable(label(Res.string.schedule_due), scale, maxLines = 2)
                    readable(label(Res.string.schedule_window), scale, maxLines = 2)
                }
                readable(title, scale)
                save("$name-$editor-top")
                readable(saveLabel, scale)
                save("$name-$editor-save")
                onNodeWithContentDescription(closeLabel).performScrollTo().performClick()
                waitForIdle()
            }
            capture("who", label(Res.string.assignment_pick_member), model::openMemberPicker)
            capture("when", label(Res.string.module_schedule_title), model::editSchedule)
            capture("effort", label(Res.string.effort_title), model::openEffort)
            capture("reminder", label(Res.string.item_add_reminder), model::openReminder)
            capture("checklist", label(Res.string.checklist_edit_title)) { model.editChecklistEntry("milk") }
            runOnIdle { model.openMemberPicker(); model.toggleAnyone() }
            controlled.beforeWrite = { error("Controlled failure") }
            onNode(hasText(saveLabel) and hasAnyAncestor(isDialog())).performScrollTo().performClick()
            readable(label(Res.string.item_action_failed), scale)
            save("$name-who-error")
            readable(saveLabel, scale)
            save("$name-who-error-save")
            assertTrue(model.uiState.value.pickingMember)
            assertTrue(model.uiState.value.pickingAnyone)
            assertTrue(model.uiState.value.isRotating)
        }
    }

    private fun ComposeUiTest.readable(text: String, scale: Float, dialog: Boolean = true, maxLines: Int? = null) {
        val matcher = if (dialog) hasText(text) and hasAnyAncestor(isDialog()) else hasText(text)
        onNode(matcher).performScrollTo().assertIsDisplayed()
        val layouts = mutableListOf<TextLayoutResult>()
        onNode(matcher, useUnmergedTree = true).performSemanticsAction(SemanticsActions.GetTextLayoutResult) {
            it(
                layouts
            )
        }
        val layout = layouts.single()
        if (maxLines != null) assertTrue(layout.lineCount <= maxLines, text)
        assertEquals(scale, layout.layoutInput.density.fontScale)
        for (line in 0 until layout.lineCount) {
            assertFalse(layout.isLineEllipsized(line), text)
            assertTrue(layout.getLineRight(line) <= layout.size.width + 1f, text)
            assertTrue(layout.getLineBottom(line) <= layout.size.height + 1f, text)
        }
    }

    private fun ComposeUiTest.save(name: String, dialog: Boolean = true) {
        val directory = File("build/issue368-visuals").apply { mkdirs() }
        File(directory, "$name.png").outputStream().use {
            assertTrue(
                (if (dialog) onNode(isDialog()) else onRoot()).captureToImage().asAndroidBitmap()
                    .compress(Bitmap.CompressFormat.PNG, 100, it)
            )
        }
    }
}
