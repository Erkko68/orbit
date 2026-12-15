package com.orbit.app.feature.spacehome.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import com.orbit.app.core.designsystem.ComposeTest
import com.orbit.app.core.designsystem.theme.OrbitTheme
import com.orbit.app.domain.model.Checklist
import com.orbit.app.domain.model.ChecklistEntry
import com.orbit.app.domain.model.ItemModules
import com.orbit.app.domain.model.ItemStatus
import com.orbit.app.domain.model.Member
import com.orbit.app.domain.model.NewItem
import com.orbit.app.domain.model.Role
import com.orbit.app.domain.model.Space
import com.orbit.app.feature.spacehome.SpaceHomeViewModel
import com.orbit.app.feature.spacehome.items.SpaceItemsTab
import com.orbit.app.testing.FakeConnectivity
import com.orbit.app.testing.FakeReceiptTextRecognizer
import com.orbit.app.testing.FakeSpaceRepository
import com.orbit.app.testing.InMemoryAuthRepository
import com.orbit.app.testing.InMemoryItemRepository
import com.orbit.app.testing.InMemoryLastSpaceRepository
import com.orbit.app.testing.InMemorySpaceRepository
import com.orbit.app.testing.startTestKoin
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.koin.core.context.stopKoin

/** Android only: the data arrives through the view model's flows, which these host tests run on the main looper. */
@OptIn(ExperimentalTestApi::class)
class SpaceHomeWithDataTest : ComposeTest() {
    private val auth = InMemoryAuthRepository()

    // The items and members tabs get their view models from Koin.
    @AfterTest
    fun stopDi() {
        stopKoin()
    }

    @Test
    fun theNameComesFirstAndTheFacesCountWhoDoesNotFit() = runComposeUiTest {
        auth.signIn("Ana", "secret")
        val spaces = FakeSpaceRepository.withMembers(
            "Ana" to Role.OWNER,
            "Ben" to Role.ADMIN,
            "Cy" to Role.MEMBER,
            "Di" to Role.MEMBER,
            "Ed" to Role.MEMBER,
            "Flo" to Role.MEMBER,
        )
        val items = InMemoryItemRepository(auth)
        startTestKoin(auth, spaces, items)
        val viewModel =
            SpaceHomeViewModel("space-1", spaces, InMemoryLastSpaceRepository(), auth, FakeConnectivity(), FakeReceiptTextRecognizer())
        setContent {
            OrbitTheme {
                SpaceHomeScreen(
                    "space-1",
                    onBack = {},
                    onOpenAccount = {},
                    onOpenItem = {},
                    onNewItem = {},
                    onOpenCompleted = {},
                    onOpenSettings = {},
                    viewModel = viewModel,
                )
            }
        }
        onNodeWithText("Flat 4B").assertIsDisplayed()
        onNodeWithContentDescription("Ana").assertExists()
        onNodeWithContentDescription("Flo").assertDoesNotExist()
        onNodeWithText("+", substring = true, useUnmergedTree = true).assertExists()
    }

    @Test
    fun listsTheItemsAndFiltersThemInTheSheet() = runComposeUiTest {
        auth.signIn("ana@orbit.app", "secret")
        val spaces = InMemorySpaceRepository(auth)
        val items = InMemoryItemRepository(auth)
        val id = spaces.createSpace("Flat 4B", accent = 0)
        items.create(id, NewItem("Book plumber"))
        val groceriesId = items.create(
            id,
            NewItem("Groceries", modules = ItemModules(checklist = Checklist(listOf(ChecklistEntry("m", "Milk")))))
        )
        val opened = mutableListOf<String>()
        startTestKoin(auth, spaces, items)
        val viewModel = SpaceHomeViewModel(id, spaces, InMemoryLastSpaceRepository(), auth, FakeConnectivity(), FakeReceiptTextRecognizer())
        setContent {
            OrbitTheme {
                SpaceHomeScreen(
                    id,
                    onBack = {},
                    onOpenAccount = {},
                    onOpenItem = { opened += it },
                    onNewItem = {},
                    onOpenCompleted = {},
                    onOpenSettings = {},
                    viewModel = viewModel,
                )
            }
        }
        onNodeWithText("Book plumber").assertExists()
        onNodeWithText("Groceries").assertExists()

        onNodeWithContentDescription("Filters").performScrollTo().performClick()
        onNode(hasText("Lists") and hasClickAction()).performScrollTo().performClick()
        onNodeWithText("Done").performClick()
        onNodeWithText("Groceries").performScrollTo().assertIsDisplayed()
        onNodeWithText("Book plumber").assertDoesNotExist()
        onNodeWithText("Groceries").performScrollTo().performClick()
        onNodeWithText("Open the list").performScrollTo().performClick()
        assertEquals(listOf(groceriesId), opened)
    }

    @Test
    fun completesAnItemInItsOpenRowAndUndoesIt() = runComposeUiTest {
        auth.signIn("ana@orbit.app", "secret")
        val space = Space("space-2", "Flat 4B", accent = 0, memberIds = listOf("ana@orbit.app"))
        val spaces = FakeSpaceRepository(space, listOf(Member("ana@orbit.app", "Ana", null, Role.OWNER)))
        val items = InMemoryItemRepository(auth)
        val itemId = items.create(space.id, NewItem("Buy bread"))
        fun status() = runBlocking { items.observeItems(space.id).first().single { it.id == itemId } }.status
        startTestKoin(auth, spaces, items)
        val opened = mutableListOf<String>()
        setContent { OrbitTheme { SpaceItemsTab(space.id, { opened += it }, {}, {}) } }

        onNodeWithText("Mark as done").assertDoesNotExist()
        onNodeWithText("Buy bread").performClick()
        onNodeWithText("Mark as done").performScrollTo().performClick()
        waitUntil { status() is ItemStatus.Done }

        onNodeWithText("Undo").performClick()
        waitUntil { status() is ItemStatus.Open }
        onNodeWithText("Buy bread").assertIsDisplayed()
        assertTrue(opened.isEmpty(), "Completing must not open the detail")
    }
}
