package com.orbit.app.feature.spacehome.items

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.v2.runComposeUiTest
import com.orbit.app.core.designsystem.ComposeTest
import com.orbit.app.core.designsystem.theme.OrbitTheme
import com.orbit.app.domain.model.Assignment
import com.orbit.app.domain.model.ItemModules
import com.orbit.app.domain.model.ItemStatus
import com.orbit.app.domain.model.Member
import com.orbit.app.domain.model.NewItem
import com.orbit.app.domain.model.Recurrence
import com.orbit.app.domain.model.Role
import com.orbit.app.domain.model.Schedule
import com.orbit.app.testing.InMemoryAuthRepository
import com.orbit.app.testing.InMemoryItemRepository
import com.orbit.app.testing.InMemorySpaceRepository
import com.orbit.app.testing.startTestKoin
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.todayIn
import org.koin.core.context.stopKoin

@OptIn(ExperimentalTestApi::class)
class SpaceItemsTabTest : ComposeTest() {
    private val auth = InMemoryAuthRepository()
    private val spaces = InMemorySpaceRepository(auth)
    private val items = InMemoryItemRepository(auth)
    private val today = Clock.System.todayIn(TimeZone.currentSystemDefault())
    private val spaceId = runBlocking {
        auth.signIn("ana@orbit.app", "secret")
        spaces.createSpace("Flat 4B", accent = 0)
    }
    private val opened = mutableListOf<String>()
    private val added = mutableListOf<LocalDate?>()
    private var history = 0

    @AfterTest
    fun stopDi() = stopKoin()

    /** The list only composes what is on screen. */
    private fun ComposeUiTest.scrollTo(matcher: SemanticsMatcher): SemanticsNodeInteraction {
        onNode(hasScrollToNodeAction()).performScrollToNode(matcher)
        return onNode(matcher)
    }

    private fun add(title: String, modules: ItemModules = ItemModules()) =
        runBlocking { items.create(spaceId, NewItem(title, modules = modules)) }

    private fun ComposeUiTest.show() {
        startTestKoin(auth, spaces, items)
        setContent {
            OrbitTheme { SpaceItemsTab(spaceId, { opened += it }, { added += it }, { history++ }) }
        }
    }

    @Test
    fun showsTheRotationTipOnlyAfterTheAssignedTaskBecomesARotation() = runComposeUiTest {
        val ana = "ana@orbit.app"
        val ben = "ben@orbit.app"
        runBlocking { spaces.addMember(spaceId, Member(ben, "Ben", null, Role.MEMBER)) }
        val itemId = add("Bins", ItemModules(assignment = Assignment.ToMembers(setOf(ana))))
        show()

        onNodeWithText("How turns work").assertDoesNotExist()
        runBlocking { items.setModule(spaceId, itemId, Assignment.Rotation(listOf(ana, ben), ana)) }
        scrollTo(hasText("How turns work")).assertExists()
    }

    @Test
    fun anEmptySpaceSaysSoAndTheAddButtonAdds() = runComposeUiTest {
        show()

        scrollTo(hasText("No items yet")).assertIsDisplayed()
        onNodeWithContentDescription("New task").performClick()
        assertEquals(listOf<LocalDate?>(null), added)
    }

    @Test
    fun goesByDayWithWhatIsLateFirstAndCountsIt() = runComposeUiTest {
        add("Book plumber")
        add("Dinner", ItemModules(schedule = Schedule(today)))
        add("Rent", ItemModules(schedule = Schedule(today.minus(1, DateTimeUnit.DAY))))
        show()

        onNodeWithText("3 to do").assertIsDisplayed()
        onNodeWithText("1 late").assertIsDisplayed()
        for (text in listOf("Yesterday · late", "Rent", "Today", "Dinner", "Any time", "Book plumber")) {
            scrollTo(hasText(text)).assertIsDisplayed()
        }
    }

    @Test
    fun aTapOpensTheRowWhichHasTheActions() = runComposeUiTest {
        val itemId = add("Book plumber")
        show()

        onNodeWithText("Mark as done").assertDoesNotExist()
        scrollTo(hasText("Book plumber")).performClick()
        scrollTo(hasText("Details")).performClick()
        assertEquals(listOf(itemId), opened)

        scrollTo(hasText("Mark as done")).performClick()
        scrollTo(hasText("Nothing to do")).assertIsDisplayed()
        assertTrue(runBlocking { items.observeItems(spaceId).first() }.single().status is ItemStatus.Done)
        onNodeWithContentDescription("Completed").performClick()
        assertEquals(1, history)
    }

    @Test
    fun theCalendarListsThePickedDayAndAddsOnIt() = runComposeUiTest {
        val itemId = add("Bins", ItemModules(schedule = Schedule(today), recurrence = Recurrence.Days(1)))
        add("Book plumber")
        show()

        onNodeWithContentDescription("Show the calendar").performClick()
        onNodeWithText("Book plumber").assertDoesNotExist()
        // In the small test window the row sits under the add button: a person scrolls it clear, the test taps it.
        scrollTo(hasText("Bins")).performSemanticsAction(SemanticsActions.OnClick)
        scrollTo(hasText("Details")).performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(listOf(itemId), opened)
        onNodeWithContentDescription("Add on", substring = true).performClick()

        scrollTo(hasContentDescription("Next month")).performClick()
        scrollTo(hasText("Today") and hasClickAction()).performClick()
        scrollTo(hasContentDescription("Show the list")).performClick()
        onNodeWithContentDescription("New task").performClick()
        assertEquals(listOf(today, null), added)
    }
}
