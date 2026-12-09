package com.orbit.app.feature.spacehome.items

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import com.orbit.app.core.designsystem.ComposeTest
import com.orbit.app.core.designsystem.component.OrbitScreen
import com.orbit.app.core.designsystem.theme.OrbitTheme
import com.orbit.app.domain.model.Assignment
import com.orbit.app.domain.model.ItemModules
import com.orbit.app.domain.model.Member
import com.orbit.app.domain.model.NewItem
import com.orbit.app.domain.model.Recurrence
import com.orbit.app.domain.model.Role
import com.orbit.app.domain.model.Schedule
import com.orbit.app.testing.InMemoryAuthRepository
import com.orbit.app.testing.InMemoryItemRepository
import com.orbit.app.testing.InMemorySpaceRepository
import com.orbit.app.testing.startTestKoin
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import org.koin.core.context.stopKoin
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class SpaceItemsTabTest : ComposeTest() {
    @Test
    fun showsTheRotationTipOnlyAfterTheAssignedTaskBecomesARotation() = runComposeUiTest {
        val auth = InMemoryAuthRepository()
        val spaces = InMemorySpaceRepository(auth)
        val items = InMemoryItemRepository(auth)
        val ana = "ana@orbit.app"
        val ben = "ben@orbit.app"
        val (spaceId, itemId) = runBlocking {
            auth.signIn(ana, "secret")
            val id = spaces.createSpace("Flat 4B", accent = 0)
            spaces.addMember(id, Member(ben, "Ben", null, Role.MEMBER))
            id to items.create(id, NewItem("Bins", modules = ItemModules(assignment = Assignment.ToMembers(setOf(ana)))))
        }
        startTestKoin(auth, spaces, items)
        try {
            setContent { OrbitTheme { OrbitScreen(scrollable = true) { SpaceItemsTab(spaceId, {}) } } }
            onNodeWithText("Bins").performScrollTo().assertExists()
            onNodeWithText("How turns work").assertDoesNotExist()
            runBlocking { items.setModule(spaceId, itemId, Assignment.Rotation(listOf(ana, ben), ana)) }
            onNodeWithText("How turns work").performScrollTo().assertExists()
        } finally {
            stopKoin()
        }
    }

    @Test
    fun emptyTasksOffersTheManualCreateFlow() = runComposeUiTest {
        val auth = InMemoryAuthRepository()
        val spaces = InMemorySpaceRepository(auth)
        val items = InMemoryItemRepository(auth)
        val spaceId = runBlocking {
            auth.signIn("ana@orbit.app", "secret")
            spaces.createSpace("Flat 4B", accent = 0)
        }
        val viewModel = SpaceItemsViewModel(spaceId, items, spaces, auth)
        var creates = 0
        setContent {
            OrbitTheme {
                OrbitScreen(scrollable = true) {
                    SpaceItemsTab(spaceId, {}, viewModel = viewModel, onNewItem = { creates++ })
                }
            }
        }
        onNodeWithText("Add a task").performScrollTo().performClick()
        assertEquals(1, creates)
    }

    @Test
    fun completedOccurrencesAreReadOnlyAndTheFinalItemGroupsThem() = runComposeUiTest {
        val auth = InMemoryAuthRepository()
        val spaces = InMemorySpaceRepository(auth)
        val items = InMemoryItemRepository(auth)
        lateinit var itemId: String
        val spaceId = runBlocking {
            auth.signIn("ana@orbit.app", "secret")
            val id = spaces.createSpace("Flat 4B", accent = 0)
            itemId = items.create(
                id,
                NewItem(
                    "Plants",
                    modules = ItemModules(
                        schedule = Schedule(LocalDate(2030, 1, 7)),
                        recurrence = Recurrence.Days(1, until = LocalDate(2030, 1, 9)),
                    ),
                ),
            )
            id
        }
        val opened = mutableListOf<String>()
        val vm = SpaceItemsViewModel(spaceId, items, spaces, auth)
        setContent {
            OrbitTheme {
                OrbitScreen(scrollable = true) {
                    SpaceItemsTab(spaceId, { opened += it }, viewModel = vm)
                }
            }
        }
        onNodeWithContentDescription("Complete Plants", useUnmergedTree = true).performScrollTo().performClick()
        onNodeWithText("Show").performScrollTo().performClick()
        onNodeWithContentDescription("Reopen Plants", useUnmergedTree = true).performScrollTo().assertIsNotEnabled()
        onAllNodesWithText("COMPLETED ON", substring = true).assertCountEquals(1)
        onAllNodesWithText("COMPLETED ON", substring = true)[0].performScrollTo().performClick()
        assertEquals(listOf(itemId), opened)

        onNodeWithContentDescription("Complete Plants", useUnmergedTree = true).performScrollTo().performClick()
        onAllNodesWithText("COMPLETED ON", substring = true).assertCountEquals(2)
        onNodeWithContentDescription("Complete Plants", useUnmergedTree = true).performScrollTo().performClick()
        onNodeWithText("Nothing to do").performScrollTo().assertExists()
        onAllNodesWithText("Plants").assertCountEquals(1)
        onAllNodesWithText("COMPLETED ON", substring = true).assertCountEquals(1)
        onNodeWithContentDescription("Reopen Plants", useUnmergedTree = true).performScrollTo().assertIsEnabled().performClick()
        onAllNodesWithText("COMPLETED ON", substring = true).assertCountEquals(3)
        onNodeWithText("Nothing to do").assertDoesNotExist()
    }
}
