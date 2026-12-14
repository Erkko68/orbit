package com.orbit.app.feature.spacehome.items

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import com.orbit.app.core.designsystem.ComposeTest
import com.orbit.app.core.designsystem.component.OrbitScreen
import com.orbit.app.core.designsystem.theme.OrbitTheme
import com.orbit.app.feature.item.ItemFace
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

@OptIn(ExperimentalTestApi::class)
class SpaceItemRowTest : ComposeTest() {
    private val today = LocalDate(2026, 11, 2)
    private var opens = 0
    private var actions = 0

    @Test
    fun onlyAnOpenItemPastItsDayIsOverdue() {
        val yesterday = SpaceItem("1", "Bins", dueDate = LocalDate(2026, 11, 1))

        assertTrue(yesterday.isOverdue(today))
        assertFalse(yesterday.copy(done = true).isOverdue(today))
        assertFalse(yesterday.copy(dueDate = today).isOverdue(today))
        assertFalse(yesterday.copy(dueDate = null).isOverdue(today))
    }

    private fun ComposeUiTest.showRow(item: SpaceItem, expanded: Boolean = false, action: String? = "Mark as done", enabled: Boolean = true) =
        setContent {
            OrbitTheme {
                OrbitScreen(scrollable = true) {
                    SpaceItemRow(item, spaceItemLabel(item, today), expanded, {}, { opens++ }, action, { actions++ }, enabled)
                }
            }
        }

    @Test
    fun closedItSaysWhoAndWhenAndKeepsTheRestForWhenItOpens() = runComposeUiTest {
        showRow(
            SpaceItem(
                id = "plumber", title = "Book the plumber", description = "Sink leaking",
                faces = listOf(ItemFace("ana", "Ana López", 1, null)), dueDate = today, dueTime = LocalTime(18, 0),
            ),
        )

        onNodeWithText("Today · 18:00").assertIsDisplayed()
        onNodeWithContentDescription("Ana López", useUnmergedTree = true).assertExists()
        onNodeWithText("Sink leaking").assertDoesNotExist()
        onNodeWithText("Mark as done").assertDoesNotExist()
    }

    @Test
    fun openItSaysTheRestAndHasBothActions() = runComposeUiTest {
        showRow(SpaceItem("plumber", "Book the plumber", description = "Sink leaking"), expanded = true)

        onNodeWithText("Sink leaking").assertExists()
        onNodeWithText("Mark as done").performScrollTo().performClick()
        onNodeWithText("Details").performScrollTo().performClick()
        assertEquals(1, actions)
        assertEquals(1, opens)
    }

    @Test
    fun theActionWaitsForTheWriteAndIsLeftOutWhenThereIsNone() = runComposeUiTest {
        showRow(SpaceItem("task", "Plants"), expanded = true, enabled = false)

        onNodeWithText("Mark as done").assertIsNotEnabled()
    }

    @Test
    fun aListSaysWhatIsLeftAndOnlyOpens() = runComposeUiTest {
        showRow(SpaceItem("list", "Pack", checklist = SpaceItemChecklist(listOf("Socks", "Tent"), total = 3)), expanded = true)

        onNodeWithText("1 of 3").assertExists()
        onNodeWithText("Socks, Tent").assertExists()
        onNodeWithText("Mark as done").assertDoesNotExist()
        onNodeWithText("Open the list").performScrollTo().performClick()
        assertEquals(1, opens)
    }
}
