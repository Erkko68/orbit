package com.orbit.app.feature.spacehome.expenses

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.v2.runComposeUiTest
import com.orbit.app.core.designsystem.ComposeTest
import com.orbit.app.core.designsystem.theme.OrbitTheme
import com.orbit.app.domain.model.Member
import com.orbit.app.domain.model.NewExpense
import com.orbit.app.domain.model.Role as MemberRole
import com.orbit.app.feature.spacehome.ui.SpaceHomeScreen
import com.orbit.app.testing.InMemoryAuthRepository
import com.orbit.app.testing.InMemoryExpenseRepository
import com.orbit.app.testing.InMemorySpaceRepository
import com.orbit.app.testing.hasVerticalScrollToNode
import com.orbit.app.testing.startTestKoin
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.time.Clock
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.todayIn
import org.koin.core.context.stopKoin

@OptIn(ExperimentalTestApi::class)
class SpaceExpenseFiltersTest : ComposeTest() {
    @AfterTest
    fun stopDi() = stopKoin()

    /** The list only composes what is on screen. */
    private fun ComposeUiTest.scrollTo(matcher: SemanticsMatcher): SemanticsNodeInteraction {
        onNode(hasVerticalScrollToNode()).performScrollToNode(matcher)
        return onNode(matcher)
    }

    @Test
    fun combinesFiltersAndKeepsThemWhenSwitchingSpaceTabs() = runComposeUiTest {
        val auth = InMemoryAuthRepository()
        val spaces = InMemorySpaceRepository(auth)
        val ledger = InMemoryExpenseRepository(auth)
        val today = Clock.System.todayIn(TimeZone.currentSystemDefault())
        val month = LocalDate(today.year, today.month, 1)
        runBlocking {
            auth.register("ana", "secret", "Ana")
            spaces.createSpace("Flat", 0)
            spaces.addMember("space-1", Member("bea", "Bea", null, MemberRole.MEMBER))
            ledger.add("space-1", NewExpense("Ana current", "ana", mapOf("ana" to 100L), month))
            ledger.add("space-1", NewExpense("Bea current", "bea", mapOf("bea" to 200L), month))
            ledger.add(
                "space-1",
                NewExpense("Ana previous", "ana", mapOf("ana" to 300L), month.minus(1, DateTimeUnit.MONTH))
            )
        }
        startTestKoin(auth, spaces, expenses = ledger)
        setContent { OrbitTheme { SpaceHomeScreen("space-1", {}, {}, {}, {}, {}, {}) } }
        val destination = hasText("Expenses") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
        onNode(destination).performClick()
        // One list, whatever the month.
        for (title in listOf("Ana current", "Bea current", "Ana previous")) scrollTo(hasText(title)).assertIsDisplayed()
        scrollTo(hasContentDescription("Filters")).performClick()
        onNodeWithText("Mine").performClick().assertIsSelected()
        onNodeWithText("Done").performClick()
        onNodeWithText("Bea current").assertDoesNotExist()

        // The filters stay when the user goes to another destination and comes back.
        onNodeWithText("Tasks").performClick()
        onNode(destination).performClick()
        onNodeWithText("Bea current").assertDoesNotExist()
        scrollTo(hasContentDescription("Filters · 1")).performClick()
        onNodeWithText("Mine").assertIsSelected()
        onNode(hasContentDescription("Bea") and isToggleable()).performScrollTo().performClick()
        onNodeWithText("Done").performClick()
        scrollTo(hasText("Bea current")).assertIsDisplayed()
        onNodeWithText("Ana current").assertDoesNotExist()

        scrollTo(hasContentDescription("Filters · 1")).performClick()
        onNodeWithText("Reimbursements").performScrollTo().performClick()
        onNodeWithText("Done").performClick()
        scrollTo(hasText("No entries match these filters.")).assertIsDisplayed()
        onNodeWithContentDescription("Filters · 2").assertIsDisplayed()
    }
}
