package com.orbit.app.feature.tidyup

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import com.orbit.app.core.designsystem.ComposeTest
import com.orbit.app.core.designsystem.theme.OrbitTheme
import com.orbit.app.domain.model.NewItem
import com.orbit.app.testing.InMemoryActivityRepository
import com.orbit.app.testing.InMemoryAuthRepository
import com.orbit.app.testing.InMemoryItemRepository
import com.orbit.app.testing.InMemorySpaceRepository
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class TidyUpSheetTest : ComposeTest() {
    private val auth = InMemoryAuthRepository()
    private val spaces = InMemorySpaceRepository(auth)
    private val items = InMemoryItemRepository(auth)
    private var dismissed = 0

    private fun ComposeUiTest.show(vararg titles: String, failures: Int = 0) {
        val spaceId = runBlocking {
            auth.signIn("ana@orbit.app", "secret")
            spaces.createSpace("Flat 4B", accent = 1).also { id -> titles.forEach { items.create(id, NewItem(it)) } }
        }
        val viewModel = TidyUpViewModel(spaceId, items, InMemoryActivityRepository(failures), spaces, auth)
        setContent { OrbitTheme { TidyUpSheet(spaceId, { dismissed++ }, viewModel = viewModel) } }
    }

    @Test
    fun saysWhyAndDeletesWhatStaysTicked() = runComposeUiTest {
        show("Bins", "Rent", "Bins", "Rent")

        onNodeWithText("Delete 2 items").assertExists()
        onNodeWithContentDescription("Keep Rent").performScrollTo().performClick()
        onAllNodesWithText("Same as another item", useUnmergedTree = true).assertCountEquals(2)
        onNodeWithText("Delete 1 item").performScrollTo().performClick()

        waitForIdle()
        assertEquals(1, dismissed)
        assertEquals(1, items.proposedDeletions.single().size)
    }

    @Test
    fun aTidySpaceSaysSo() = runComposeUiTest {
        show("Bins", "Rent")

        onNodeWithText("Nothing to tidy up", substring = true).assertIsDisplayed()
        onNodeWithText("Delete", substring = true).assertDoesNotExist()
    }

    @Test
    fun aFailedReadOffersARetry() = runComposeUiTest {
        show("Bins", "Bins", failures = 1)

        onNodeWithText("The space could not be read", substring = true).assertIsDisplayed()
        onNodeWithText("Try again").performScrollTo().performClick()

        onNodeWithText("Delete 1 item").assertExists()
    }
}
