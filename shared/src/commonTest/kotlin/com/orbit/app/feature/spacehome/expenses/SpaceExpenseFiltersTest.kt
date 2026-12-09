package com.orbit.app.feature.spacehome.expenses

import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runComposeUiTest
import com.orbit.app.core.designsystem.ComposeTest
import com.orbit.app.core.designsystem.theme.OrbitTheme
import com.orbit.app.domain.model.Member
import com.orbit.app.domain.model.NewExpense
import com.orbit.app.domain.model.Role as MemberRole
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import com.orbit.app.feature.spacehome.ui.SpaceHomeScreen
import com.orbit.app.testing.InMemoryAuthRepository
import com.orbit.app.testing.InMemoryExpenseRepository
import com.orbit.app.testing.InMemorySpaceRepository
import com.orbit.app.testing.startTestKoin
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.todayIn
import org.koin.core.context.stopKoin
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.time.Clock

@OptIn(ExperimentalTestApi::class)
class SpaceExpenseFiltersTest : ComposeTest() {
    @AfterTest
    fun stopDi() = stopKoin()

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
        setContent {
            OrbitTheme {
                SpaceHomeScreen("space-1", {}, {}, {}, {}, {}, {})
            }
        }
        val destination = hasText("Expenses") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
        onNode(destination).performClick()
        onNodeWithText("Ana current").performScrollTo().assertIsDisplayed()
        onNodeWithText("Bea current").performScrollTo().assertIsDisplayed()
        onNodeWithText("Ana previous").assertDoesNotExist()
        onNodeWithContentDescription("Filters").performScrollTo().performClick()
        onNodeWithText("Mine").performClick().assertIsSelected()
        onNodeWithText("Done").performClick()
        onNodeWithText("Bea current").assertDoesNotExist()
        onNodeWithContentDescription("Previous month").performScrollTo().performClick()
        onNodeWithText("Ana previous").performScrollTo().assertIsDisplayed()
        onNodeWithText("Ana current").assertDoesNotExist()

        // The filters stay when the user goes to another destination and comes back.
        onNodeWithText("Tasks").performClick()
        onNode(destination).performClick()
        onNodeWithText("Ana previous").performScrollTo().assertIsDisplayed()
        onNodeWithContentDescription("Filters · 1").performScrollTo().performClick()
        onNodeWithText("Mine").assertIsSelected()
        onNodeWithContentDescription("Close").performClick()

        onNodeWithContentDescription("Filters · 1").performScrollTo().performClick()
        onNode(hasContentDescription("Bea") and isToggleable()).performScrollTo().performClick()
        onNodeWithText("Done").performClick()
        onNodeWithText("No entries match this month and these filters.").performScrollTo().assertIsDisplayed()
        onNodeWithContentDescription("Next month").performScrollTo().performClick()
        onNodeWithText("Bea current").performScrollTo().assertIsDisplayed()
        onNodeWithText("Ana current").assertDoesNotExist()

        onNodeWithContentDescription("Filters · 1").performScrollTo().performClick()
        onNodeWithText("Reimbursements").performScrollTo().performClick()
        onNodeWithText("Done").performClick()
        onNodeWithText("No entries match this month and these filters.").performScrollTo().assertIsDisplayed()
        onNodeWithContentDescription("Filters · 2").performScrollTo().assertIsDisplayed()
    }
}
