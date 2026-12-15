package com.orbit.app.feature.spacehome

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.v2.runComposeUiTest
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
import com.orbit.app.testing.InMemorySpaceRepository
import com.orbit.app.testing.hasVerticalScrollToNode
import com.orbit.app.testing.startTestKoin
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.time.Clock
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import org.koin.core.context.stopKoin

@OptIn(ExperimentalTestApi::class)
class ItemFiltersTabTest : ComposeTest() {
    @AfterTest
    fun stopDi() = stopKoin()

    /** The list only composes what is on screen. */
    private fun ComposeUiTest.scrollTo(matcher: SemanticsMatcher): SemanticsNodeInteraction {
        onNode(hasVerticalScrollToNode()).performScrollToNode(matcher)
        return onNode(matcher)
    }

    @Test
    fun theListAndTheCalendarShareTheFilters() = runComposeUiTest {
        val auth = InMemoryAuthRepository()
        val spaces = InMemorySpaceRepository(auth)
        val items = InMemoryItemRepository(auth)
        val today = Clock.System.todayIn(TimeZone.currentSystemDefault())
        runBlocking {
            auth.register("ana", "secret", "Ana")
            val id = spaces.createSpace("Flat", 0)
            spaces.addMember(id, Member("bea", "Bea", null, Role.MEMBER))
            items.create(
                id,
                NewItem(
                    "Bins",
                    modules = ItemModules(
                        schedule = Schedule(today),
                        assignment = Assignment.Rotation(listOf("ana", "bea"), "bea")
                    )
                )
            )
            items.create(
                id,
                NewItem(
                    "Shopping",
                    modules = ItemModules(
                        schedule = Schedule(today),
                        assignment = Assignment.ToMembers(setOf("ana")),
                        checklist = Checklist(listOf(ChecklistEntry("milk", "Milk")))
                    )
                )
            )
        }
        startTestKoin(auth, spaces, items)
        setContent { OrbitTheme { SpaceHomeScreen("space-1", {}, {}, {}, {}, {}, {}) } }
        onNodeWithContentDescription("Filters").performClick()
        onNode(hasText("Bea") and hasAnyAncestor(isDialog())).performScrollTo().performClick()
        onNodeWithText("Chores").performScrollTo().performClick().assertIsSelected()
        onNodeWithText("Done").performScrollTo().performClick()
        scrollTo(hasText("Bins")).assertIsDisplayed()
        onNodeWithText("Shopping").assertDoesNotExist()

        onNodeWithContentDescription("Show the calendar").performClick()
        scrollTo(hasText("Bins")).assertIsDisplayed()
        onNodeWithText("Shopping").assertDoesNotExist()
        scrollTo(hasContentDescription("Filters · 2")).performClick()
        onNode(hasContentDescription("Bea") and isToggleable()).assertIsOn()
        onNodeWithText("Bills").performScrollTo().performClick()
        onNodeWithText("Done").performScrollTo().performClick()
        scrollTo(hasText("Nothing on this day")).assertIsDisplayed()

        scrollTo(hasContentDescription("Show the list")).performClick()
        onNodeWithContentDescription("Filters · 2").performClick()
        onNodeWithText("Mine").performScrollTo().performClick().assertIsSelected()
        onNodeWithText("Lists").performScrollTo().performClick()
        onNodeWithText("Done").performScrollTo().performClick()
        scrollTo(hasText("Shopping")).assertIsDisplayed()
        onNodeWithText("Bins").assertDoesNotExist()
    }
}
