package com.orbit.app.feature.spacehome.calendar

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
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
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.todayIn
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Clock

@OptIn(ExperimentalTestApi::class)
class SpaceCalendarTabTest : ComposeTest() {
    @Test
    fun projectedRowsOpenTheRealItemButCannotCompleteIt() = runComposeUiTest {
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
        val viewModel = SpaceCalendarViewModel(spaceId, items, spaces)
        val opened = mutableListOf<String>()
        setContent {
            OrbitTheme {
                OrbitScreen(scrollable = true) {
                    SpaceCalendarTab(spaceId, { opened += it }, viewModel = viewModel)
                }
            }
        }
        onNodeWithContentDescription("Complete Bins", useUnmergedTree = true)
            .performScrollTo().assertIsEnabled()
        runOnIdle {
            val tomorrow = today.plus(1, DateTimeUnit.DAY)
            if (tomorrow.month != today.month) viewModel.nextMonth()
            viewModel.selectDay(tomorrow)
        }
        onNodeWithContentDescription("Complete Bins", useUnmergedTree = true)
            .performScrollTo().assertIsNotEnabled()
        onNodeWithText("Bins").performScrollTo().performClick()
        assertEquals(listOf(itemId), opened)
    }
}
