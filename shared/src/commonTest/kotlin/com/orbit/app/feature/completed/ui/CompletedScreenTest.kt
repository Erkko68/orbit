package com.orbit.app.feature.completed.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import com.orbit.app.core.designsystem.ComposeTest
import com.orbit.app.core.designsystem.theme.OrbitTheme
import com.orbit.app.domain.model.NewItem
import com.orbit.app.feature.completed.CompletedViewModel
import com.orbit.app.testing.InMemoryAuthRepository
import com.orbit.app.testing.InMemoryItemRepository
import com.orbit.app.testing.InMemorySpaceRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.runBlocking

@OptIn(ExperimentalTestApi::class)
class CompletedScreenTest : ComposeTest() {
    private val auth = InMemoryAuthRepository()
    private val items = InMemoryItemRepository(auth)
    private val spaces = InMemorySpaceRepository(auth)
    private val spaceId = runBlocking {
        auth.register("ana", "secret", "Ana")
        spaces.createSpace("Flat", 0)
    }

    @Test
    fun aRowOpensToReopenTheItemOrSeeIt() = runComposeUiTest {
        val itemId = runBlocking { items.create(spaceId, NewItem("Bins")).also { items.complete(spaceId, it, null) } }
        val opened = mutableListOf<String>()
        val viewModel = CompletedViewModel(spaceId, items, spaces, auth)
        setContent { OrbitTheme { CompletedScreen(spaceId, {}, { opened += it }, viewModel) } }

        onNodeWithText("Today").assertIsDisplayed()
        onNodeWithText("Ana · ", substring = true).assertIsDisplayed()
        onNodeWithText("Bins").performClick()
        onNodeWithText("Details").performClick()
        assertEquals(listOf(itemId), opened)
        onNodeWithText("Reopen").performClick()
        onNodeWithText("Nothing completed yet").assertIsDisplayed()
    }

    @Test
    fun nothingCompletedSaysSoAndBackLeaves() = runComposeUiTest {
        var backs = 0
        val viewModel = CompletedViewModel(spaceId, items, spaces, auth)
        setContent { OrbitTheme { CompletedScreen(spaceId, { backs++ }, {}, viewModel) } }

        onNodeWithText("Nothing completed yet").assertIsDisplayed()
        onNodeWithContentDescription("Back").performClick()
        assertEquals(1, backs)
    }
}
