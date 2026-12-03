package com.orbit.app.feature.account.export

import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runComposeUiTest
import com.orbit.app.core.designsystem.ComposeTest
import com.orbit.app.core.designsystem.theme.OrbitTheme
import com.orbit.app.core.share.JsonFileSharer
import com.orbit.app.domain.repository.ExportCategory
import com.orbit.app.feature.account.AccountViewModel
import com.orbit.app.feature.account.ui.AccountScreen
import com.orbit.app.testing.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.koin.core.context.loadKoinModules
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class ExportDataSheetTest : ComposeTest() {
    private val categories = listOf("Profile", "Space memberships", "Items", "Completions and reopenings", "Expenses")

    @Test
    fun explainsScopeAllowsSelectionAndRetriesFailure() = runComposeUiTest {
        val repository = FakePersonalDataRepository().apply { failure = IllegalStateException("offline") }
        var shared = ""
        val vm = ExportDataViewModel(repository, JsonFileSharer { shared = it })
        setContent { OrbitTheme { ExportDataSheet({}, vm) } }
        onNodeWithText("Includes your profile", substring = true).assertIsDisplayed()
        onNodeWithText("An internet connection", substring = true).performScrollTo().assertIsDisplayed()
        categories.forEach { onNodeWithText(it).performScrollTo().performClick() }
        onNodeWithText("Export", substring = false).performScrollTo().assertIsNotEnabled()
        onNodeWithText("Expenses").performScrollTo().performClick()
        onNodeWithText("Export", substring = false).performScrollTo().performClick()
        waitUntil { vm.uiState.value.failed }
        onNodeWithText("Could not prepare or share", substring = true).performScrollTo().assertIsDisplayed()
        repository.failure = null
        onNodeWithText("Export", substring = false).performScrollTo().performClick()
        waitUntil { vm.uiState.value.shared }
        assertEquals(repository.contents, shared)
        assertEquals(setOf(ExportCategory.EXPENSES), repository.requests.last())
    }

    @Test
    fun progressDisablesSharingAndCloseResetsSelection() = runComposeUiTest {
        val repository = FakePersonalDataRepository().apply { gate = CompletableDeferred() }
        val vm = ExportDataViewModel(repository, JsonFileSharer {})
        var dismissed = false
        setContent { OrbitTheme { ExportDataSheet({ dismissed = true }, vm) } }
        onNodeWithText("Profile").performScrollTo().performClick()
        onNodeWithText("Export", substring = false).performScrollTo().performClick()
        onNodeWithText("Preparing…").performScrollTo().assertIsNotEnabled()
        onNodeWithContentDescription("Close").performScrollTo().performClick()
        waitUntil { dismissed }
        assertEquals(ExportCategory.entries.toSet(), vm.uiState.value.selected)
    }

    @Test
    fun accountRowOpensTheExportSheetThroughKoin() = runComposeUiTest {
        val auth = InMemoryAuthRepository().apply { runBlocking { register("ana@orbit.app", "secret", "Ana") } }
        val spaces = InMemorySpaceRepository(auth)
        startTestKoin(auth, spaces)
        try {
            loadKoinModules(module {
                single<com.orbit.app.domain.repository.PersonalDataRepository> { FakePersonalDataRepository() }
                single<JsonFileSharer> { JsonFileSharer {} }
            })
            setContent { OrbitTheme { AccountScreen({}, AccountViewModel(auth, spaces)) } }
            onNodeWithText("Export my data").performScrollTo().performClick()
            onNodeWithText("Profile").performScrollTo().assertIsDisplayed()
            assertTrue(onAllNodesWithText("Export my data").fetchSemanticsNodes().isNotEmpty())
        } finally {
            stopKoin()
        }
    }
}
