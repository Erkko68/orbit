package com.orbit.app.feature.spacesettings.ui

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runComposeUiTest
import com.orbit.app.core.currencyLabel
import com.orbit.app.core.designsystem.ComposeTest
import com.orbit.app.core.designsystem.theme.OrbitTheme
import com.orbit.app.core.share.TextSharer
import com.orbit.app.domain.model.Member
import com.orbit.app.domain.model.Permissions
import com.orbit.app.domain.model.Role
import com.orbit.app.domain.repository.SpaceRepository
import com.orbit.app.feature.member.SpaceMembersViewModel
import com.orbit.app.feature.member.fairness.FairnessViewModel
import com.orbit.app.testing.InMemoryItemRepository
import com.orbit.app.feature.spacesettings.SpaceSettingsViewModel
import com.orbit.app.feature.spacesettings.invite.InviteViewModel
import com.orbit.app.feature.spacesettings.notifications.NotificationsViewModel
import com.orbit.app.testing.RecordingPushTopics
import com.orbit.app.testing.InMemoryAuthRepository
import com.orbit.app.testing.InMemoryInvitationRepository
import com.orbit.app.testing.InMemorySpaceRepository
import com.orbit.app.testing.startTestKoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.koin.core.context.stopKoin
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class SpaceSettingsScreenTest : ComposeTest() {
    private val auth = InMemoryAuthRepository()
    private val spaces = InMemorySpaceRepository(auth)
    private val items = InMemoryItemRepository(auth)
    private var gone = 0
    private var activityOpened = 0
    private val opened = mutableListOf<String>()

    /** Ana owns Flat 4B. Ben is an admin of it and Cy a plain member. */
    private fun ComposeUiTest.showSettingsAs(
        email: String,
        repository: SpaceRepository = spaces,
        otherMembers: Boolean = true,
        push: RecordingPushTopics = RecordingPushTopics(),
    ) {
        runBlocking {
            auth.signIn("ana@orbit.app", "secret")
            spaces.createSpace("Flat 4B", accent = 1)
            if (otherMembers) {
                spaces.addMember("space-1", Member("ben@orbit.app", "Ben", photoUrl = null, role = Role.ADMIN))
                spaces.addMember("space-1", Member("cy@orbit.app", "Cy", photoUrl = null, role = Role.MEMBER))
            }
            auth.signOut()
            auth.signIn(email, "secret")
        }
        setContent {
            OrbitTheme {
                SpaceSettingsScreen(
                    "space-1",
                    onBack = {},
                    onOpenMember = { opened += it },
                    onOpenActivity = { activityOpened++ },
                    onGone = { gone++ },
                    viewModel = SpaceSettingsViewModel("space-1", repository, auth),
                    membersViewModel = SpaceMembersViewModel("space-1", repository, auth),
                    inviteViewModel = InviteViewModel("space-1", InMemoryInvitationRepository(auth), repository, auth),
                    sharer = TextSharer {},
                    fairnessViewModel = FairnessViewModel("space-1", items, repository),
                    notificationsViewModel = NotificationsViewModel("space-1", repository, auth, push),
                )
            }
        }
    }

    private fun spaceNow() = runBlocking { spaces.observeSpaces().first().single() }

    @Test
    fun theOwnerSeesTheSharedEffectBeforeConfirmingArchive() = runComposeUiTest {
        showSettingsAs("ana@orbit.app")

        onNodeWithText("Archive space").performScrollTo().performClick()
        onNodeWithText("The space will be read-only until restored.", substring = true)
            .assertIsDisplayed()
        assertEquals(false, spaceNow().archived)
        onNodeWithContentDescription("Close").performClick()
        onNodeWithText("Archive for everyone").assertDoesNotExist()
        assertEquals(false, spaceNow().archived)

        onNodeWithText("Archive space").performScrollTo().performClick()
        onNodeWithText("Archive for everyone").performScrollTo().performClick()
        runOnIdle { assertEquals(1, gone) }
        assertEquals(true, spaceNow().archived)
        onNodeWithText("Edit name").assertDoesNotExist()
        onNodeWithText("Delete space").assertDoesNotExist()
        onNodeWithText("Restore space").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun anyMemberTurnsTheirOwnNoticesOffAndOn() = runComposeUiTest {
        showSettingsAs("cy@orbit.app")

        onNodeWithText("Completed items").performScrollTo().assertIsOn().performClick()
        onNodeWithText("Completed items").assertIsOff()
        onNodeWithText("Assignments").performScrollTo().assertIsOn()
        onNodeWithText("Completed items").performClick()
        onNodeWithText("Completed items").assertIsOn()
    }

    @Test
    fun aPhoneThatCannotReceivePushesShowsNoNotificationSwitches() = runComposeUiTest {
        showSettingsAs("cy@orbit.app", push = RecordingPushTopics(canReceive = false))

        onNodeWithText("Completed items").assertDoesNotExist()
        onNodeWithText("Assignments").assertDoesNotExist()
    }

    @Test
    fun anOwnerAloneInTheSpaceCanInviteFromTheMembersSection() = runComposeUiTest {
        showSettingsAs("ana@orbit.app", otherMembers = false)

        onNodeWithText("No other members yet").performScrollTo().assertIsDisplayed()
        onNodeWithText("Invite people").performScrollTo().performClick()
        onNodeWithText("Share").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun membersShowTheMeasuredShareAgainstTheEqualShare() = runComposeUiTest {
        showSettingsAs("ana@orbit.app")
        runBlocking {
            val id = items.create(
                "space-1", com.orbit.app.domain.model.NewItem(
                    "Bins",
                    modules = com.orbit.app.domain.model.ItemModules(effort = com.orbit.app.domain.model.Effort(3)),
                )
            )
            items.complete("space-1", id, null)
        }
        // The share comes from the fairness ViewModel's flow, which iOS's waitForIdle does not always wait for.
        waitUntil(timeoutMillis = 5_000L) { onAllNodesWithText("100% · equal share 33%").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("100% · equal share 33%").performScrollTo().assertIsDisplayed()
        onNodeWithText("Effort · last 30 days").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun theOwnerSeesEverythingTheyCanDo() = runComposeUiTest {
        showSettingsAs("ana@orbit.app")

        onNodeWithText("Flat 4B").assertIsDisplayed()
        onNodeWithText("Save").assertDoesNotExist()
        onNodeWithText("Invite people").performScrollTo().assertIsDisplayed()
        onNodeWithText("Delete space").performScrollTo().assertIsDisplayed()
        onNodeWithText("Leave space").assertDoesNotExist()
    }

    @Test
    fun theOwnerSwitchesWhatMembersMayDo() = runComposeUiTest {
        showSettingsAs("ana@orbit.app")

        onNodeWithText("Members can").performScrollTo().assertIsDisplayed()
        onNodeWithText("Plan for everyone").performScrollTo().assertIsOn().assertIsEnabled().performClick()
        waitForIdle()
        assertEquals(Permissions(plan = false), spaceNow().permissions)
        onNodeWithText("Plan for everyone").assertIsOff()
        onNodeWithText("Send invitations").performScrollTo().assertIsOff()
    }

    @Test
    fun aPlainMemberReadsWhatMembersMayDoAndInvitesWhenAllowed() = runComposeUiTest {
        showSettingsAs("cy@orbit.app")
        runBlocking {
            auth.signIn("ana@orbit.app", "secret")
            spaces.setPermissions("space-1", Permissions(invite = true))
            auth.signIn("cy@orbit.app", "secret")
        }
        waitForIdle()

        onNodeWithText("Plan for everyone").performScrollTo().assertIsOn().assertIsNotEnabled().performClick()
        assertEquals(Permissions(invite = true), spaceNow().permissions)
        onNodeWithText("Invite people").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun aPlainMemberSeesTheMembersAndLeaving() = runComposeUiTest {
        showSettingsAs("cy@orbit.app")

        onNodeWithText("Flat 4B").assertDoesNotExist()
        onNodeWithText("Invite people").assertDoesNotExist()
        onNodeWithText("Members").assertIsDisplayed()
        onNodeWithText("You").performScrollTo().assertIsDisplayed()
        onNodeWithText("Leave space").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun theMembersListTheOwnerFirstWithTheirRoles() = runComposeUiTest {
        showSettingsAs("cy@orbit.app")

        onNodeWithText("3").assertIsDisplayed()
        onNodeWithText("Owner").assertIsDisplayed()
        onNodeWithText("Admin").assertIsDisplayed()
        onNodeWithText("Member").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun aMemberRowOpensTheirScreen() = runComposeUiTest {
        showSettingsAs("ana@orbit.app")

        onNodeWithText("Ben").performScrollTo().performClick()

        assertEquals(listOf("ben@orbit.app"), opened)
    }

    /** Without the assistant: it needs neither its switch nor its consent. */
    @Test
    fun everyMemberTidiesUpTheSpace() = runComposeUiTest {
        startTestKoin(auth = auth, spaces = spaces, items = items)
        try {
            showSettingsAs("cy@orbit.app")

            onNodeWithText("Tidy up").performScrollTo().performClick()

            onNodeWithText("Nothing to tidy up", substring = true).assertExists()
        } finally {
            stopKoin()
        }
    }

    @Test
    fun everyMemberOpensTheActivity() = runComposeUiTest {
        showSettingsAs("cy@orbit.app")

        onNodeWithText("Activity").performScrollTo().performClick()

        assertEquals(1, activityOpened)
    }

    @Test
    fun invitesInASheet() = runComposeUiTest {
        showSettingsAs("ana@orbit.app")

        onNodeWithText("Invite people").performScrollTo().performClick()

        onNodeWithText("Share").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun savesTheNewName() = runComposeUiTest {
        showSettingsAs("ana@orbit.app")

        onNodeWithText("Edit name").performScrollTo().performClick()
        onNode(hasSetTextAction()).performTextReplacement("Flat 4C")
        onNodeWithText("Save").performClick()

        // The sheet closing is what says the save went through, so look at it before the repository.
        onNodeWithText("Save").assertDoesNotExist()
        assertEquals("Flat 4C", spaceNow().name)
    }

    @Test
    fun cannotSaveABlankName() = runComposeUiTest {
        showSettingsAs("ana@orbit.app")

        onNodeWithText("Edit name").performScrollTo().performClick()
        onNode(hasSetTextAction()).performTextReplacement("   ")

        onNodeWithText("Save").assertIsNotEnabled()
    }

    @Test
    fun saysWhenTheChangesCouldNotBeSaved() = runComposeUiTest {
        val offline = object : SpaceRepository by spaces {
            override suspend fun renameSpace(spaceId: String, name: String) =
                error("Could not reach the server")
        }
        showSettingsAs("ana@orbit.app", offline)
        onNodeWithText("Edit name").performScrollTo().performClick()
        onNode(hasSetTextAction()).performTextReplacement("Flat 4C")

        onNodeWithText("Save").performClick()

        onNodeWithText("Could not save the changes. Try again.").assertIsDisplayed()
        onNodeWithText("Save").assertIsEnabled()
        assertEquals("Flat 4B", spaceNow().name)
    }

    @Test
    fun changesTheCurrencyInASheetThatSaysNothingIsConverted() = runComposeUiTest {
        showSettingsAs("ana@orbit.app")

        onNodeWithText(currencyLabel("EUR")).performScrollTo().performClick()
        onNodeWithText("Amounts are not converted", substring = true).assertIsDisplayed()
        onNode(hasSetTextAction()).performTextReplacement("usd")
        onNodeWithText(currencyLabel("JPY")).assertDoesNotExist()
        onNodeWithText(currencyLabel("USD")).performClick()

        waitForIdle()
        assertEquals("USD", spaceNow().currency)
        onNodeWithText(currencyLabel("USD")).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun keepsTheCurrencySheetOpenWhenTheChangeFails() = runComposeUiTest {
        val offline = object : SpaceRepository by spaces {
            override suspend fun changeCurrency(spaceId: String, currency: String) =
                error("Could not reach the server")
        }
        showSettingsAs("ana@orbit.app", offline)
        onNodeWithText(currencyLabel("EUR")).performScrollTo().performClick()
        onNode(hasSetTextAction()).performTextReplacement("usd")
        onNodeWithText(currencyLabel("USD")).performClick()

        onNodeWithText("Could not change the currency. Try again.").assertIsDisplayed()
        onNodeWithContentDescription("Close").performClick()
        waitForIdle()
        onNodeWithText("Could not change the currency. Try again.").assertDoesNotExist()
        assertEquals("EUR", spaceNow().currency)
    }

    @Test
    fun aPlainMemberDoesNotSeeTheCurrency() = runComposeUiTest {
        showSettingsAs("cy@orbit.app")

        onNodeWithText(currencyLabel("EUR")).assertDoesNotExist()
    }

    @Test
    fun aMemberLeavesAfterConfirming() = runComposeUiTest {
        showSettingsAs("cy@orbit.app")
        onNodeWithText("Leave space").performScrollTo().performClick()

        onNodeWithText("Leave").performClick()

        waitForIdle()
        assertEquals(1, gone)
        val members = runBlocking { spaces.observeMembers("space-1").first() }
        assertEquals(listOf("ana@orbit.app", "ben@orbit.app"), members.map { it.userId })
    }

    @Test
    fun theOwnerDeletesTheSpaceAfterConfirming() = runComposeUiTest {
        showSettingsAs("ana@orbit.app")

        onNodeWithText("Delete space").performScrollTo().performClick()
        onNodeWithText("Delete this space?").assertIsDisplayed()
        onNodeWithText("Delete").performClick()

        waitForIdle()
        assertEquals(1, gone)
        assertEquals(emptyList(), runBlocking { spaces.observeSpaces().first() })
    }

    @Test
    fun cancellingTheDeleteChangesNothing() = runComposeUiTest {
        showSettingsAs("ana@orbit.app")
        onNodeWithText("Delete space").performScrollTo().performClick()

        onNodeWithText("Cancel").performClick()

        onNodeWithText("Delete this space?").assertDoesNotExist()
        assertEquals(0, gone)
        assertEquals("Flat 4B", spaceNow().name)
    }

    @Test
    fun saysWhenLeavingFailed() = runComposeUiTest {
        val failing = object : SpaceRepository by spaces {
            override suspend fun leaveSpace(spaceId: String) = error("Could not reach the server")
        }
        showSettingsAs("cy@orbit.app", failing)
        onNodeWithText("Leave space").performScrollTo().performClick()

        onNodeWithText("Leave").performClick()

        onNodeWithText("Could not leave the space. Try again.").assertIsDisplayed()
        assertEquals(0, gone)
    }
}
