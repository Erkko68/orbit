package com.orbit.app.feature.spacehome.calendar

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import com.orbit.app.core.designsystem.ComposeTest
import com.orbit.app.core.designsystem.component.OrbitScreen
import com.orbit.app.core.designsystem.theme.OrbitTheme
import com.orbit.app.domain.model.ItemModules
import com.orbit.app.domain.model.NewItem
import com.orbit.app.domain.model.Recurrence
import com.orbit.app.domain.model.Schedule
import com.orbit.app.testing.InMemoryAuthRepository
import com.orbit.app.testing.InMemoryItemRepository
import com.orbit.app.testing.InMemorySpaceRepository
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.minus
import kotlinx.datetime.todayIn
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Clock

@OptIn(ExperimentalTestApi::class)
class SpaceCalendarTabTest : ComposeTest() {
    @Test
    fun anEmptyDayHandsItsDateToTheAddButtonWithoutARowOfItsOwn() = runComposeUiTest {
        val auth = InMemoryAuthRepository()
        val spaces = InMemorySpaceRepository(auth)
        val items = InMemoryItemRepository(auth)
        val spaceId = runBlocking {
            auth.signIn("ana@orbit.app", "secret")
            spaces.createSpace("Flat 4B", accent = 0)
        }
        val viewModel = SpaceCalendarViewModel(spaceId, items, spaces, auth)
        var date: LocalDate? = null
        setContent {
            OrbitTheme {
                OrbitScreen(scrollable = true) {
                    SpaceCalendarTab(spaceId, {}, { date = it }, viewModel = viewModel)
                }
            }
        }
        val selected = Clock.System.todayIn(TimeZone.currentSystemDefault()).plus(1, DateTimeUnit.DAY)
        runOnIdle {
            if (selected.month != viewModel.uiState.value.selected?.month) viewModel.nextMonth()
            viewModel.selectDay(selected)
        }
        onNodeWithText("Nothing on this day").performScrollTo().assertIsDisplayed()
        onNodeWithText("Add a task").assertDoesNotExist()
        runOnIdle { assertEquals(selected, date) }
    }

    @Test
    fun agendaKeepsOverdueItemsAndATapOpensTheItemWithoutCompletingIt() = runComposeUiTest {
        var lateId = ""
        val today = Clock.System.todayIn(TimeZone.currentSystemDefault())
        val auth = InMemoryAuthRepository()
        val spaces = InMemorySpaceRepository(auth)
        val items = InMemoryItemRepository(auth)
        val (spaceId, itemId) = runBlocking {
            auth.signIn("ana@orbit.app", "secret")
            val id = spaces.createSpace("Flat 4B", accent = 0)
            lateId = items.create(
                id, NewItem(
                    "Late", modules = ItemModules(
                        schedule = Schedule(today.minus(1, DateTimeUnit.DAY)),
                    )
                )
            )
            id to items.create(
                id, NewItem(
                    "Bins", modules = ItemModules(
                        schedule = Schedule(today), recurrence = Recurrence.Days(1),
                    )
                )
            )
        }
        val vm = SpaceCalendarViewModel(spaceId, items, spaces, auth)
        val opened = mutableListOf<String>()
        setContent {
            OrbitTheme {
                OrbitScreen(scrollable = true) {
                    SpaceCalendarTab(spaceId, { opened += it }, onDayPicked = {}, viewModel = vm)
                }
            }
        }
        onNodeWithText("List").performScrollTo().performClick()
        onNodeWithText("Overdue").performScrollTo().assertIsDisplayed()
        onNodeWithText("Late").performScrollTo().assertIsDisplayed()
        onAllNodesWithText("Bins").onFirst().performScrollTo().performClick()
        assertEquals(listOf(itemId), opened)
        onNodeWithText("Late").performScrollTo().performClick()
        assertEquals(listOf(itemId, lateId), opened)
        // Completing happens in the item: the calendar has no check to tap by mistake.
        onNodeWithContentDescription("Complete Late", useUnmergedTree = true).assertDoesNotExist()
        onNodeWithContentDescription("Complete Bins", useUnmergedTree = true).assertDoesNotExist()
        runOnIdle {
            val stored = runBlocking { items.observeItems(spaceId).first().first { it.id == itemId } }
            assertEquals(today, stored.modules.schedule?.date)
        }
    }

    @Test
    fun projectedRowsOpenTheRealItem() = runComposeUiTest {
        val today = Clock.System.todayIn(TimeZone.currentSystemDefault())
        val auth = InMemoryAuthRepository()
        val spaces = InMemorySpaceRepository(auth)
        val items = InMemoryItemRepository(auth)
        val (spaceId, itemId) = runBlocking {
            auth.signIn("ana@orbit.app", "secret")
            val spaceId = spaces.createSpace("Flat 4B", accent = 0)
            spaceId to items.create(
                spaceId, NewItem(
                    "Bins", modules = ItemModules(
                        schedule = Schedule(today), recurrence = Recurrence.Days(1)
                    )
                )
            )
        }
        val viewModel = SpaceCalendarViewModel(spaceId, items, spaces, auth)
        val opened = mutableListOf<String>()
        setContent {
            OrbitTheme {
                OrbitScreen(scrollable = true) {
                    SpaceCalendarTab(spaceId, { opened += it }, onDayPicked = {}, viewModel = viewModel)
                }
            }
        }
        onNodeWithText("Bins").performScrollTo().assertIsDisplayed()
        runOnIdle {
            val tomorrow = today.plus(1, DateTimeUnit.DAY)
            if (tomorrow.month != today.month) viewModel.nextMonth()
            viewModel.selectDay(tomorrow)
        }
        onNodeWithText("Bins").performScrollTo().performClick()
        assertEquals(listOf(itemId), opened)
    }
}
