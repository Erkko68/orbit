package com.orbit.app.core

import android.graphics.Bitmap
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runComposeUiTest
import com.orbit.app.core.designsystem.ComposeTest
import com.orbit.app.core.designsystem.component.*
import com.orbit.app.core.designsystem.theme.OrbitTheme
import com.orbit.app.domain.model.*
import com.orbit.app.feature.newspace.NewSpaceViewModel
import com.orbit.app.feature.newspace.ui.NewSpaceScreen
import com.orbit.app.feature.spacesettings.currency.CurrencySheet
import com.orbit.app.feature.spacesettings.currency.currencyOptions
import com.orbit.app.feature.spacesettings.SpaceSettingsViewModel
import com.orbit.app.feature.spacesettings.ui.SpaceSettingsScreen
import com.orbit.app.feature.expense.ExpenseViewModel
import com.orbit.app.feature.expense.ui.ExpenseScreen
import com.orbit.app.feature.spacehome.expenses.SpaceExpensesTab
import com.orbit.app.feature.spacehome.expenses.SpaceExpensesViewModel
import com.orbit.app.feature.item.ui.ItemScreen
import com.orbit.app.testing.*
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import org.koin.core.context.stopKoin
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import orbit.shared.generated.resources.*
import org.jetbrains.compose.resources.getString
import kotlin.test.*

@OptIn(ExperimentalTestApi::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CurrencyScreensVisualTest : ComposeTest() {
    @AfterTest
    fun cleanup() {
        RuntimeEnvironment.setFontScale(1f); stopKoin()
    }

    @Test
    @Config(qualifiers = "en-rGB-w360dp-h800dp-mdpi")
    fun enLight100() = verify("en", false, 1.0f)

    @Test
    @Config(qualifiers = "en-rGB-w360dp-h800dp-mdpi")
    fun enLight150() = verify("en", false, 1.5f)

    @Test
    @Config(qualifiers = "en-rGB-w360dp-h800dp-mdpi")
    fun enLight200() = verify("en", false, 2.0f)

    @Test
    @Config(qualifiers = "en-rGB-w360dp-h800dp-mdpi")
    fun enDark100() = verify("en", true, 1.0f)

    @Test
    @Config(qualifiers = "en-rGB-w360dp-h800dp-mdpi")
    fun enDark150() = verify("en", true, 1.5f)

    @Test
    @Config(qualifiers = "en-rGB-w360dp-h800dp-mdpi")
    fun enDark200() = verify("en", true, 2.0f)

    @Test
    @Config(qualifiers = "it-rIT-w360dp-h800dp-mdpi")
    fun itLight100() = verify("it", false, 1.0f)

    @Test
    @Config(qualifiers = "it-rIT-w360dp-h800dp-mdpi")
    fun itLight150() = verify("it", false, 1.5f)

    @Test
    @Config(qualifiers = "it-rIT-w360dp-h800dp-mdpi")
    fun itLight200() = verify("it", false, 2.0f)

    @Test
    @Config(qualifiers = "it-rIT-w360dp-h800dp-mdpi")
    fun itDark100() = verify("it", true, 1.0f)

    @Test
    @Config(qualifiers = "it-rIT-w360dp-h800dp-mdpi")
    fun itDark150() = verify("it", true, 1.5f)

    @Test
    @Config(qualifiers = "it-rIT-w360dp-h800dp-mdpi")
    fun itDark200() = verify("it", true, 2.0f)

    @Test
    @Config(qualifiers = "es-rES-w360dp-h800dp-mdpi")
    fun esLight100() = verify("es", false, 1.0f)

    @Test
    @Config(qualifiers = "es-rES-w360dp-h800dp-mdpi")
    fun esLight150() = verify("es", false, 1.5f)

    @Test
    @Config(qualifiers = "es-rES-w360dp-h800dp-mdpi")
    fun esLight200() = verify("es", false, 2.0f)

    @Test
    @Config(qualifiers = "es-rES-w360dp-h800dp-mdpi")
    fun esDark100() = verify("es", true, 1.0f)

    @Test
    @Config(qualifiers = "es-rES-w360dp-h800dp-mdpi")
    fun esDark150() = verify("es", true, 1.5f)

    @Test
    @Config(qualifiers = "es-rES-w360dp-h800dp-mdpi")
    fun esDark200() = verify("es", true, 2.0f)

    @Test
    @Config(qualifiers = "ca-rES-w360dp-h800dp-mdpi")
    fun caLight100() = verify("ca", false, 1.0f)

    @Test
    @Config(qualifiers = "ca-rES-w360dp-h800dp-mdpi")
    fun caLight150() = verify("ca", false, 1.5f)

    @Test
    @Config(qualifiers = "ca-rES-w360dp-h800dp-mdpi")
    fun caLight200() = verify("ca", false, 2.0f)

    @Test
    @Config(qualifiers = "ca-rES-w360dp-h800dp-mdpi")
    fun caDark100() = verify("ca", true, 1.0f)

    @Test
    @Config(qualifiers = "ca-rES-w360dp-h800dp-mdpi")
    fun caDark150() = verify("ca", true, 1.5f)

    @Test
    @Config(qualifiers = "ca-rES-w360dp-h800dp-mdpi")
    fun caDark200() = verify("ca", true, 2.0f)
    private fun verify(language: String, dark: Boolean, scale: Float) = runComposeUiTest {
        RuntimeEnvironment.setFontScale(scale)
        val auth = InMemoryAuthRepository()
        val spaces = InMemorySpaceRepository(auth)
        val ledger = InMemoryExpenseRepository(auth)
        val items = InMemoryItemRepository(auth)
        val kwd = requireNotNull(SpaceCurrency.of("KWD"))
        var itemId = ""
        runBlocking {
            auth.signIn("ana", "secret")
            spaces.createSpace("Home", 0, kwd)
            spaces.addMember("space-1", Member("bea", "Beatrice", null, Role.MEMBER))
            ledger.add(
                "space-1",
                NewExpense(
                    "Shopping",
                    "ana",
                    mapOf("ana" to 12345L, "bea" to 12345L),
                    LocalDate(2026, 12, 1),
                    amountDecimals = 3
                )
            )
            itemId = items.create(
                "space-1",
                NewItem(
                    "Shopping",
                    modules = ItemModules(cost = Cost("ana", mapOf("bea" to 12345L), amountDecimals = 3))
                )
            )
        }
        startTestKoin(auth, spaces, items = items, expenses = ledger)
        val page = mutableStateOf(0)
        val newSpace = NewSpaceViewModel(spaces, PendingInvitation(), FakeConnectivity())
        val settings = SpaceSettingsViewModel("space-1", spaces, auth)
        val expense = ExpenseViewModel("space-1", "", "", "", ledger, spaces, auth, items)
        val tab = SpaceExpensesViewModel("space-1", ledger, spaces, auth)
        setContent {
            OrbitTheme(darkTheme = dark) {
                when (page.value) {
                    0 -> NewSpaceScreen({}, {}, {}, newSpace)
                    1 -> SpaceSettingsScreen("space-1", {}, {}, {}, {}, viewModel = settings)
                    2 -> ExpenseScreen("space-1", "", {}, viewModel = expense)
                    3 -> OrbitScreen(scrollable = true) { SpaceExpensesTab("space-1", {}, viewModel = tab) }
                    4 -> ItemScreen("space-1", itemId, {})
                    else -> CurrencySheet(
                        kwd, "JPY", currencyOptions("JPY"), {}, {}, {}, onSave = {},
                        canSave = true, precisionFailed = page.value == 5, failed = page.value == 6
                    )
                }
            }
        }
        val directory =
            File("build/issue-111-screens/$language-${if (dark) "dark" else "light"}-$scale").apply { mkdirs() }

        fun capture(name: String) {
            mainClock.advanceTimeBy(1500)
            waitForIdle()
            val roots =
                if (onAllNodes(isDialog()).fetchSemanticsNodes().isNotEmpty()) onAllNodes(isDialog()) else onAllNodes(
                    isRoot()
                )
            for (index in roots.fetchSemanticsNodes().indices) File(directory, "$name-$index.png").outputStream().use {
                assertTrue(roots[index].captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it))
            }
            val save = runBlocking { getString(Res.string.space_settings_save) }
            val buttons = onAllNodes(hasText(save) and hasAnyAncestor(isDialog()))
            if (buttons.fetchSemanticsNodes().isNotEmpty()) {
                buttons[0].performScrollTo().assertIsDisplayed()
                File(directory, "$name-bottom.png").outputStream().use {
                    assertTrue(
                        onNode(isDialog()).captureToImage().asAndroidBitmap()
                            .compress(Bitmap.CompressFormat.PNG, 100, it)
                    )
                }
            }
        }
        capture("creation")
        runOnIdle { newSpace.openCurrency() }; capture("creation-picker")
        val shortcuts = newSpace.uiState.value.currencyOptions.take(4)
        assertEquals(listOf("EUR", "USD", "GBP", "JPY"), shortcuts.map { it.currency.code })
        val yen = onNode(hasText(shortcuts.last().label) and hasAnyAncestor(isDialog()))
        yen.performScrollTo().assertIsDisplayed()
        capture("creation-shortcuts")
        runOnIdle { newSpace.searchCurrency("no-matching-currency") }; capture("creation-empty")
        runOnIdle { newSpace.dismissCurrency(); page.value = 1 }; capture("settings")
        runOnIdle { settings.openCurrency(); settings.searchCurrency("KWD") }; capture("settings-picker")
        runOnIdle { settings.searchCurrency("not-a-currency") }; capture("settings-empty")
        runOnIdle { settings.dismissCurrency(); page.value = 2 }
        runOnIdle {
            expense.onTitleChange("Shopping"); expense.onAmountChange(
            moneyInput(
                24690,
                deviceMoneyLocale(),
                3
            )
        )
        }
        capture("expense")
        runOnIdle { expense.openSplitPicker() }; capture("split-picker")
        runOnIdle { expense.dismissSplitPicker(); page.value = 3 }; capture("balances")
        runOnIdle { page.value = 4 }; capture("item-cost")
        runOnIdle { page.value = 5 }; capture("precision-error")
        runOnIdle { page.value = 6 }; capture("save-error")
    }
}
