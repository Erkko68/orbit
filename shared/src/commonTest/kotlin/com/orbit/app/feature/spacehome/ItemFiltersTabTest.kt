package com.orbit.app.feature.spacehome

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runComposeUiTest
import com.orbit.app.core.designsystem.ComposeTest
import com.orbit.app.core.designsystem.theme.OrbitTheme
import com.orbit.app.domain.model.*
import com.orbit.app.feature.spacehome.ui.SpaceHomeScreen
import com.orbit.app.testing.*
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

    @Test
    fun bothTabsFilterByMemberAndKindAndKeepIndependentSelections() = runComposeUiTest {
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
        fun tab(name: String) = onNode(
            hasText(name) and SemanticsMatcher.expectValue(
                SemanticsProperties.Role,
                androidx.compose.ui.semantics.Role.Tab
            )
        )
        onNodeWithText("Filters").performScrollTo().performClick()
        onNode(hasText("Bea") and hasAnyAncestor(isDialog())).performScrollTo().performClick()
        onNodeWithText("Chores").performScrollTo().performClick().assertIsSelected()
        onNodeWithText("Done").performScrollTo().performClick()
        onNodeWithText("Bins").performScrollTo().assertIsDisplayed()
        onAllNodesWithText("Shopping").assertCountEquals(0)
        tab("Tasks").performClick()
        onNodeWithText("Person: All").performScrollTo().assertIsNotSelected().performClick()
        onNodeWithText("Mine").performScrollTo().performClick()
        onNodeWithText("Type: All").performScrollTo().assertIsNotSelected().performClick()
        onNodeWithText("Lists").performScrollTo().performClick()
        onNodeWithText("Shopping").performScrollTo().assertIsDisplayed()
        onAllNodesWithText("Bins").assertCountEquals(0)
        tab("Calendar").performClick()
        onNodeWithText("Filters · 2").performScrollTo().assertIsSelected().performClick()
        onNode(hasContentDescription("Bea") and isToggleable()).assertIsOn()
        onNodeWithText("Chores").performScrollTo().assertIsSelected()
        onNodeWithText("Bills").performScrollTo().performClick()
        onNodeWithText("Done").performScrollTo().performClick()
        onNodeWithText("Nothing on this day").performScrollTo().assertIsDisplayed()
        onNodeWithText("Filters · 2").performScrollTo().performClick()
        onNodeWithText("All").performScrollTo().performClick()
        onNodeWithText("All kinds").performScrollTo().performClick()
        onNodeWithText("Done").performScrollTo().performClick()
        onNodeWithText("Filters").performScrollTo().assertIsNotSelected()
        onNodeWithText("Shopping").performScrollTo().assertIsDisplayed()
        tab("Tasks").performClick()
        onNodeWithText("Person: Mine").performScrollTo().assertIsSelected()
        onNodeWithText("Type: Lists").performScrollTo().assertIsSelected()
    }
}
