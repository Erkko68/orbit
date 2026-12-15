package com.orbit.app.core.navigation

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import com.orbit.app.core.PendingInvitation
import com.orbit.app.core.designsystem.ComposeTest
import com.orbit.app.core.designsystem.theme.OrbitTheme
import com.orbit.app.core.network.Connectivity
import com.orbit.app.core.notification.ReminderSync
import com.orbit.app.core.notification.SpaceTopicSync
import com.orbit.app.core.receipt.ReceiptTextRecognizer
import com.orbit.app.core.share.TextSharer
import com.orbit.app.core.speech.Dictation
import com.orbit.app.di.featureModule
import com.orbit.app.domain.model.Checklist
import com.orbit.app.domain.model.ChecklistEntry
import com.orbit.app.domain.model.InterviewQuestion
import com.orbit.app.domain.model.InterviewStep
import com.orbit.app.domain.model.ItemModules
import com.orbit.app.domain.model.NewExpense
import com.orbit.app.domain.model.NewItem
import com.orbit.app.domain.model.Plan
import com.orbit.app.domain.model.SpaceProposal
import com.orbit.app.domain.repository.AssistantRepository
import com.orbit.app.domain.repository.AuthRepository
import com.orbit.app.domain.repository.ExpenseRepository
import com.orbit.app.domain.repository.InvitationRepository
import com.orbit.app.domain.repository.ItemRepository
import com.orbit.app.domain.repository.LastSpaceRepository
import com.orbit.app.domain.repository.PlanRepository
import com.orbit.app.domain.repository.SpaceRepository
import com.orbit.app.testing.FakeConnectivity
import com.orbit.app.testing.FakeDictation
import com.orbit.app.testing.FakeReceiptTextRecognizer
import com.orbit.app.testing.InMemoryAuthRepository
import com.orbit.app.testing.InMemoryExpenseRepository
import com.orbit.app.testing.InMemoryInvitationRepository
import com.orbit.app.testing.InMemoryItemRepository
import com.orbit.app.testing.InMemoryLastSpaceRepository
import com.orbit.app.testing.InMemoryPlanRepository
import com.orbit.app.testing.InMemorySpaceRepository
import com.orbit.app.testing.RecordingNotificationScheduler
import com.orbit.app.testing.RecordingPushTopics
import com.orbit.app.testing.ScriptedAssistantRepository
import com.russhwolf.settings.MapSettings
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.koin.mp.KoinPlatform

/**
 * The whole shell through Koin, as the app runs it. Android only: it drives a real NavHost, which
 * needs the activity's back dispatcher and view model store.
 */
private const val FRAME = 16L

@OptIn(ExperimentalTestApi::class)
class OrbitNavHostTest : ComposeTest() {
    private val auth = InMemoryAuthRepository()
    private val spaces = InMemorySpaceRepository(auth)
    private val items = InMemoryItemRepository(auth)
    private val ledger = InMemoryExpenseRepository(auth)
    private val lastSpace = InMemoryLastSpaceRepository()
    private var assistant = ScriptedAssistantRepository(
        listOf(InterviewStep.Ask(InterviewQuestion("who", "Who is the space for?", emptyList(), false, true))),
    )

    @BeforeTest
    fun startDi() {
        startKoin {
            modules(
                module {
                    single<AuthRepository> { auth }
                    single<AssistantRepository> { assistant }
                    single<Dictation> { FakeDictation() }
                    single<ReceiptTextRecognizer> { FakeReceiptTextRecognizer() }
                    single<SpaceRepository> { spaces }
                    single<ItemRepository> { items }
                    single<ExpenseRepository> { ledger }
                    single<LastSpaceRepository> { lastSpace }
                    single<InvitationRepository> { InMemoryInvitationRepository(auth) }
                    single<TextSharer> { TextSharer {} }
                    single<PlanRepository> { InMemoryPlanRepository(spaces, items) }
                    single<Connectivity> { FakeConnectivity() }
                    single { ReminderSync(auth, spaces, items, RecordingNotificationScheduler(), MapSettings()) }
                    single { SpaceTopicSync(auth, spaces, RecordingPushTopics(), MapSettings()) }
                },
                featureModule,
            )
        }
    }

    @AfterTest
    fun stopDi() {
        stopKoin()
    }

    /** Signs in with one space, opens it from the list and returns the test to the space's home. */
    private fun ComposeUiTest.openTheFlat() {
        runBlocking {
            auth.signIn("ana@orbit.app", "secret")
            spaces.createSpace("Flat 4B", accent = 0)
        }
        setContent { OrbitTheme { OrbitNavHost() } }
        onNodeWithText("Flat 4B").performScrollTo().performClick()
        onNodeWithContentDescription("New task").assertIsDisplayed()
    }

    private fun tab(name: String) =
        hasText(name) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)

    /** Runs [taps] with the clock still, so each lands while the last one's transition is under way. */
    private fun ComposeUiTest.quickly(taps: ComposeUiTest.() -> Unit) {
        mainClock.autoAdvance = false
        taps()
        mainClock.autoAdvance = true
        waitForIdle()
    }

    @Test
    fun aTapOnTheBarWhileTheLastOneStillSlidesIsNotLost() = runComposeUiTest {
        openTheFlat()
        quickly {
            onNode(tab("Expenses")).performClick()
            // Past halfway: a slide cut short here stops nearer Expenses than Tasks.
            mainClock.advanceTimeBy(FRAME * 12)
            onNode(tab("Tasks")).performClick()
        }
        onNode(tab("Tasks")).assertIsSelected()
        onNodeWithContentDescription("New task").assertIsDisplayed()
    }

    @Test
    fun aDoubleTapOnBackLeavesOneScreen() = runComposeUiTest {
        openTheFlat()
        onNodeWithContentDescription("Completed").performClick()
        quickly {
            mainClock.advanceTimeBy(FRAME * 30)
            onNodeWithContentDescription("Back").performClick()
            mainClock.advanceTimeBy(FRAME)
            onNodeWithContentDescription("Back").performClick()
        }
        onNodeWithContentDescription("New task").assertIsDisplayed()
    }

    @Test
    fun aDoubleTapOpensOneScreen() = runComposeUiTest {
        openTheFlat()
        quickly {
            onNodeWithContentDescription("Completed").performClick()
            mainClock.advanceTimeBy(FRAME)
            onNodeWithContentDescription("Completed").performClick()
        }
        onNodeWithContentDescription("Back").performClick()
        onNodeWithContentDescription("New task").assertIsDisplayed()
    }

    @Test
    fun backWhileTheScreenStillSlidesInIsNotLost() = runComposeUiTest {
        openTheFlat()
        quickly {
            onNodeWithContentDescription("Completed").performClick()
            mainClock.advanceTimeBy(FRAME * 2)
            onNodeWithContentDescription("Back").performClick()
        }
        onNodeWithContentDescription("New task").assertIsDisplayed()
        onNodeWithContentDescription("Back").assertDoesNotExist()
    }

    @Test
    fun theEmptyListOpensTheAssistantAndClosingReturnsToIt() = runComposeUiTest {
        runBlocking { auth.signIn("ana@orbit.app", "secret") }
        setContent { OrbitTheme { OrbitNavHost() } }
        onNodeWithText("Set up with the assistant").performScrollTo().performClick()
        onNodeWithText("Before the assistant starts").performScrollTo().assertIsDisplayed()
        onNodeWithText("Accept").performClick()
        onNodeWithText("What are you planning?").assertExists()
        assertEquals(0, assistant.calls.size)
        onNodeWithContentDescription("Close").performClick()
        onNodeWithText("No spaces yet").assertIsDisplayed()
    }

    @Test
    fun returningFromTheAssistantKeepsTheNameOfTheNewSpace() = runComposeUiTest {
        runBlocking { auth.signIn("ana@orbit.app", "secret") }
        setContent { OrbitTheme { OrbitNavHost() } }
        onNodeWithContentDescription("New space").performClick()
        onAllNodes(hasSetTextAction())[0].performScrollTo().performTextInput("Trip to Rome")
        onNodeWithText("Set up with the assistant").performScrollTo().performClick()
        onNodeWithContentDescription("Close").performClick()
        onNodeWithText("Trip to Rome").performScrollTo().assertIsDisplayed()
        onNodeWithText("Create space").performScrollTo().performClick()
        onNodeWithText("No items yet").assertExists()
        assertEquals("Trip to Rome", runBlocking { spaces.observeSpaces().first().single().name })
    }

    @Test
    fun savingAPlanCreatesItsSpaceWithTheItemsAndOpensIt() = runComposeUiTest {
        val plan = Plan(SpaceProposal("New flat", accent = 0), listOf(NewItem("Bins")))
        assistant = ScriptedAssistantRepository(listOf(InterviewStep.PlanReady(plan)))
        runBlocking {
            auth.signIn("ana@orbit.app", "secret")
            auth.acceptAiConsent()
        }
        setContent { OrbitTheme { OrbitNavHost() } }
        onNodeWithText("Set up with the assistant").performScrollTo().performClick()
        onNode(hasSetTextAction()).performTextInput("A flat for three")
        onNodeWithContentDescription("Send").performClick()

        assertEquals(emptyList(), runBlocking { spaces.observeSpaces().first() })
        onNodeWithText("Save to New flat").performClick()

        waitUntil { runBlocking { spaces.observeSpaces().first() }.isNotEmpty() }
        val space = runBlocking { spaces.observeSpaces().first() }.single()
        assertEquals(listOf("Bins"), runBlocking { items.observeItems(space.id).first() }.map { it.title })
        onNodeWithText("1 to do").assertIsDisplayed()
    }

    @Test
    fun theHistoryButtonOpensWhatIsCompletedAndBackReturns() = runComposeUiTest {
        runBlocking {
            auth.signIn("ana@orbit.app", "secret")
            val spaceId = spaces.createSpace("Flat 4B", accent = 0)
            items.complete(spaceId, items.create(spaceId, NewItem("Book plumber")), null)
        }
        setContent { OrbitTheme { OrbitNavHost() } }
        onNodeWithText("Flat 4B").performScrollTo().performClick()
        onNodeWithText("Book plumber").assertDoesNotExist()
        onNodeWithContentDescription("Completed").performClick()
        onNodeWithText("Book plumber").assertIsDisplayed()
        onNodeWithContentDescription("Back").performClick()
        onNodeWithContentDescription("New task").assertIsDisplayed()
    }

    @Test
    fun anExpenseFromAnItemLinksBackToIt() = runComposeUiTest {
        runBlocking {
            auth.signIn("ana@orbit.app", "secret")
            val spaceId = spaces.createSpace("Flat 4B", accent = 0)
            val itemId = items.create(
                spaceId, NewItem(
                    "Weekly shopping", modules = ItemModules(
                        checklist = Checklist(listOf(ChecklistEntry("milk", "Milk"))),
                    )
                )
            )
            ledger.add(
                spaceId,
                NewExpense("Weekly shopping", "ana", mapOf("ana" to 1000L), LocalDate(2026, 11, 13), itemId = itemId),
            )
        }
        setContent { OrbitTheme { OrbitNavHost() } }
        onNodeWithText("Flat 4B").performScrollTo().performClick()
        onNodeWithText("Expenses").performClick()
        onNodeWithText("Weekly shopping").performScrollTo().performClick()
        onNodeWithText("Source activity").performScrollTo().performClick()
        onNode(hasScrollAction()).performScrollToNode(hasText("Milk"))
        onNodeWithText("Milk").assertIsDisplayed()
    }

    @Test
    fun signsInCreatesASpaceAndSwitchesBack() = runComposeUiTest {
        setContent {
            OrbitTheme {
                OrbitNavHost()
            }
        }
        onNodeWithText("Email address").performTextInput("ana@orbit.app")
        onNodeWithText("Password").performTextInput("secret")
        onNodeWithText("Sign in").performScrollTo().performClick()

        onNodeWithText("No spaces yet").assertIsDisplayed()
        onNodeWithContentDescription("New space").performClick()
        onAllNodes(hasSetTextAction())[0].performTextInput("Flat 4B")
        onNodeWithText("Create space").performScrollTo().performClick()

        onNodeWithText("No items yet").performScrollTo().assertIsDisplayed()
        onNodeWithText("Flat 4B").performClick()
        onNodeWithContentDescription("New space").assertIsDisplayed()
    }

    @Test
    fun createsAnAccountFromSignInAndLandsInTheSpaces() = runComposeUiTest {
        setContent {
            OrbitTheme {
                OrbitNavHost()
            }
        }
        onNodeWithText("Create account").performScrollTo().performClick()
        onNodeWithText("Create your account").assertIsDisplayed()

        onNodeWithText("Email address").performTextInput("ana@orbit.app")
        onNodeWithText("Password").performTextInput("12345678")
        onNodeWithText("Confirm password").performTextInput("12345678")
        onNodeWithText("Create account").performScrollTo().performClick()

        onNodeWithText("No spaces yet").assertIsDisplayed()
        onNodeWithText("Create your account").assertDoesNotExist()
    }

    @Test
    fun goesBackToSignInFromCreateAccount() = runComposeUiTest {
        setContent {
            OrbitTheme {
                OrbitNavHost()
            }
        }
        onNodeWithText("Create account").performScrollTo().performClick()
        onNodeWithText("Create your account").assertIsDisplayed()

        onNodeWithText("Sign in").performScrollTo().performClick()

        // Sign-in comes back scrolled where it was left, down at "Create account".
        onNodeWithText("Welcome back").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun signingOutGoesBackToSignIn() = runComposeUiTest {
        runBlocking { auth.signIn("ana@orbit.app", "secret") }
        setContent {
            OrbitTheme {
                OrbitNavHost()
            }
        }
        onNodeWithContentDescription("New space").assertIsDisplayed()

        auth.signOut()

        onNodeWithText("Welcome back").assertIsDisplayed()
        onNodeWithContentDescription("New space").assertDoesNotExist()
    }

    @Test
    fun opensAnItemThroughKoinChangesItAndReturnsToTheSpace() = runComposeUiTest {
        runBlocking {
            auth.signIn("ana@orbit.app", "secret")
            val spaceId = spaces.createSpace("Flat 4B", accent = 0)
            items.create(spaceId, NewItem("Book plumber"))
        }
        setContent { OrbitTheme { OrbitNavHost() } }
        onNodeWithText("Flat 4B").performScrollTo().performClick()
        onNodeWithText("Book plumber").performScrollTo().performClick()
        // In the small test window the row sits under the add button: a person scrolls it clear, the test taps it.
        onNodeWithText("Details").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        onNodeWithText("Mark as done").performClick()
        onNodeWithText("Reopen").assertIsDisplayed()
        onNodeWithContentDescription("Back to space").performClick()
        onNodeWithContentDescription("New task").assertIsDisplayed()
        onNodeWithContentDescription("Completed").performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("Book plumber").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("Book plumber").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun opensIntoTheLastSpaceAndSwitchesToTheList() = runComposeUiTest {
        runBlocking {
            auth.signIn("ana@orbit.app", "secret")
            lastSpace.remember(spaces.createSpace("Flat 4B", accent = 0))
        }
        setContent { OrbitTheme { OrbitNavHost() } }

        onNodeWithText("No items yet").performScrollTo().assertIsDisplayed()
        onNodeWithText("Flat 4B").performClick()

        onNodeWithContentDescription("New space").assertIsDisplayed()
        onNodeWithText("No items yet").assertDoesNotExist()
    }

    @Test
    fun opensTheListWhenTheLastSpaceIsNoLongerTheUsers() = runComposeUiTest {
        runBlocking {
            auth.signIn("ana@orbit.app", "secret")
            spaces.createSpace("Flat 4B", accent = 0)
        }
        lastSpace.remember("a-space-ana-left")
        setContent { OrbitTheme { OrbitNavHost() } }

        onNodeWithContentDescription("New space").assertIsDisplayed()
        onNodeWithText("No items yet").assertDoesNotExist()
        assertNull(lastSpace.lastSpaceId())
    }

    @Test
    fun remembersTheSpaceTheUserOpens() = runComposeUiTest {
        val spaceId = runBlocking {
            auth.signIn("ana@orbit.app", "secret")
            spaces.createSpace("Flat 4B", accent = 0)
        }
        setContent { OrbitTheme { OrbitNavHost() } }

        onNodeWithText("Flat 4B").performScrollTo().performClick()

        onNodeWithText("No items yet").performScrollTo().assertIsDisplayed()
        assertEquals(spaceId, lastSpace.lastSpaceId())
    }

    @Test
    fun anInvitationLinkBringsTheNewSpaceScreenToJoin() = runComposeUiTest {
        runBlocking {
            auth.signIn("ana@orbit.app", "secret")
            lastSpace.remember(spaces.createSpace("Flat 4B", accent = 0))
        }
        setContent { OrbitTheme { OrbitNavHost() } }
        onNodeWithText("No items yet").performScrollTo().assertIsDisplayed()

        KoinPlatform.getKoin().get<PendingInvitation>().offer("orbit://join/ABCD2345")

        onNodeWithText("Create space").performScrollTo().assertIsDisplayed()
        onNodeWithText("ABCD2345").performScrollTo().assertIsDisplayed()
        onNodeWithText("No items yet").assertDoesNotExist()
    }

    @Test
    fun anInvitationLinkOpenedWhileSignedOutWaitsForTheNewSpaceScreenAfterSigningIn() = runComposeUiTest {
        KoinPlatform.getKoin().get<PendingInvitation>().offer("orbit://join/ABCD2345")
        setContent { OrbitTheme { OrbitNavHost() } }
        onNodeWithText("Welcome back").assertIsDisplayed()

        runBlocking { auth.signIn("ana@orbit.app", "secret") }

        onNodeWithText("Create space").performScrollTo().assertIsDisplayed()
        onNodeWithText("ABCD2345").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun anInvitationLinkOpenedInsideASpaceBringsTheNewSpaceScreen() = runComposeUiTest {
        runBlocking {
            auth.signIn("ana@orbit.app", "secret")
            spaces.createSpace("Flat 4B", accent = 0)
        }
        setContent { OrbitTheme { OrbitNavHost() } }
        // Opened from the list, so the list is under the space and keeps its view model.
        onNodeWithText("Flat 4B").performScrollTo().performClick()
        onNodeWithText("No items yet").performScrollTo().assertIsDisplayed()

        KoinPlatform.getKoin().get<PendingInvitation>().offer("orbit://join/ABCD2345")

        onNodeWithText("Create space").performScrollTo().assertIsDisplayed()
        onNodeWithText("ABCD2345").performScrollTo().assertIsDisplayed()
        onNodeWithText("No items yet").assertDoesNotExist()
    }
}
