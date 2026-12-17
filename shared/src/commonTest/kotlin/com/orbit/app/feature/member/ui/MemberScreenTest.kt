package com.orbit.app.feature.member.ui

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import com.orbit.app.core.designsystem.ComposeTest
import com.orbit.app.core.designsystem.theme.OrbitTheme
import com.orbit.app.domain.model.Assignment
import com.orbit.app.domain.model.ItemModules
import com.orbit.app.domain.model.Member
import com.orbit.app.domain.model.NewItem
import com.orbit.app.domain.model.Role
import com.orbit.app.domain.repository.SpaceRepository
import com.orbit.app.feature.member.SpaceMembersViewModel
import com.orbit.app.testing.InMemoryAuthRepository
import com.orbit.app.testing.InMemoryItemRepository
import com.orbit.app.testing.InMemorySpaceRepository
import com.orbit.app.testing.startTestKoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import org.koin.core.context.stopKoin
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class MemberScreenTest : ComposeTest() {
    private val auth = InMemoryAuthRepository()
    private val spaces = InMemorySpaceRepository(auth)
    private val items = InMemoryItemRepository(auth)
    private val opened = mutableListOf<String>()
    private var wentBack = 0

    /**
     * Ana owns Flat 4B. Ben is an admin of it and Cy a plain member, who has the bins. What a member has resolves its
     * view model through Koin.
     */
    private fun ComposeUiTest.showMemberAs(email: String, userId: String, repository: SpaceRepository = spaces) {
        runBlocking {
            auth.signIn("ana@orbit.app", "secret")
            spaces.createSpace("Flat 4B", accent = 1)
            spaces.addMember("space-1", Member("ben@orbit.app", "Ben", photoUrl = null, role = Role.ADMIN))
            spaces.addMember("space-1", Member("cy@orbit.app", "Cy", photoUrl = null, role = Role.MEMBER))
            val bins = NewItem("Take the bins out", modules = ItemModules(assignment = Assignment.ToMembers(setOf("cy@orbit.app"))))
            items.create("space-1", bins)
            auth.signOut()
            auth.signIn(email, "secret")
        }
        startTestKoin(auth, repository, items)
        setContent {
            OrbitTheme {
                MemberScreen(
                    "space-1",
                    userId,
                    onBack = { wentBack++ },
                    onOpenItem = { opened += it },
                    viewModel = SpaceMembersViewModel("space-1", repository, auth),
                )
            }
        }
    }

    private fun roleOf(userId: String) =
        runBlocking { spaces.observeMembers("space-1").first().single { it.userId == userId }.role }

    @Test
    fun memberShowsTheirEffortTimeAndTheirShare() = runComposeUiTest {
        showMemberAs("cy@orbit.app", "cy@orbit.app")
        runBlocking {
            val id = items.create(
                "space-1", NewItem(
                    "Done", modules = ItemModules(effort = com.orbit.app.domain.model.Effort(90)),
                )
            )
            items.complete("space-1", id, null)
        }
        // The share comes from the fairness ViewModel's flow, which iOS's waitForIdle does not always wait for.
        waitUntil(timeoutMillis = 5_000L) { onAllNodesWithText("100% · equal share 33%").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("100% · equal share 33%").performScrollTo().assertIsDisplayed()
        onNodeWithText("1 h 30 min of 1 h 30 min · rounded percentages").performScrollTo().assertIsDisplayed()
    }

    @AfterTest
    fun tearDown() {
        stopKoin()
    }

    @Test
    fun showsWhoTheyAreAndWhatTheyHaveWhichOpensTheItem() = runComposeUiTest {
        showMemberAs("cy@orbit.app", "cy@orbit.app")

        onNodeWithText("Cy").assertIsDisplayed()
        onNodeWithText("MEMBER").assertIsDisplayed()
        onNodeWithText("Has").performScrollTo().assertIsDisplayed()
        onNodeWithText("Take the bins out").performScrollTo().performClick()

        assertEquals(listOf("item-1"), opened)
    }

    @Test
    fun onlyTheOwnerSeesTheRoleRow() = runComposeUiTest {
        showMemberAs("ben@orbit.app", "cy@orbit.app")

        onNodeWithText("MEMBER").assertIsDisplayed()
        onNodeWithText("Role").assertDoesNotExist()
        onNodeWithText("Nothing here yet").assertDoesNotExist()
    }

    @Test
    fun theOwnerMakesAMemberAdminFromTheSheet() = runComposeUiTest {
        showMemberAs("ana@orbit.app", "cy@orbit.app")

        onNodeWithText("Role").performClick()
        onNodeWithText("Make owner").assertDoesNotExist()
        onNodeWithText("Admin").performClick()

        waitForIdle()
        assertEquals(Role.ADMIN, roleOf("cy@orbit.app"))
        onNodeWithText("ADMIN").assertIsDisplayed()
    }

    @Test
    fun theOwnerMakesAnAdminAMemberAgain() = runComposeUiTest {
        showMemberAs("ana@orbit.app", "ben@orbit.app")

        onNodeWithText("Role").performClick()
        onNodeWithText("Member").performClick()

        waitForIdle()
        assertEquals(Role.MEMBER, roleOf("ben@orbit.app"))
    }

    @Test
    fun handsTheSpaceOverAfterTheDialog() = runComposeUiTest {
        showMemberAs("ana@orbit.app", "ben@orbit.app")
        onNodeWithText("Role").performClick()

        onNodeWithText("Make owner").performClick()
        onNodeWithText("Hand Flat 4B to Ben?").assertIsDisplayed()
        onNodeWithText("Hand it over").assertIsNotEnabled()
        onNodeWithContentDescription("I understand only Ben can give it back").performClick()
        onNodeWithText("Hand it over").assertIsEnabled().performClick()

        onNodeWithText("Hand Flat 4B to Ben?").assertDoesNotExist()
        assertEquals(Role.OWNER, roleOf("ben@orbit.app"))
        assertEquals(Role.ADMIN, roleOf("ana@orbit.app"))
    }

    @Test
    fun cancellingTheHandoverChangesNothing() = runComposeUiTest {
        showMemberAs("ana@orbit.app", "ben@orbit.app")
        onNodeWithText("Role").performClick()
        onNodeWithText("Make owner").performClick()

        onNodeWithText("Cancel").performClick()

        onNodeWithText("Hand Flat 4B to Ben?").assertDoesNotExist()
        assertEquals(Role.ADMIN, roleOf("ben@orbit.app"))
    }

    @Test
    fun saysWhenTheRoleCouldNotBeChanged() = runComposeUiTest {
        val offline = object : SpaceRepository by spaces {
            override suspend fun changeRole(spaceId: String, userId: String, role: Role) =
                error("Could not reach the server")
        }
        showMemberAs("ana@orbit.app", "cy@orbit.app", offline)
        onNodeWithText("Role").performClick()

        onNodeWithText("Admin").performClick()

        onNodeWithText("Could not change the role. Try again.").assertIsDisplayed()
        assertEquals(Role.MEMBER, roleOf("cy@orbit.app"))
    }

    @Test
    fun saysWhenTheMemberIsGone() = runComposeUiTest {
        showMemberAs("ana@orbit.app", "someone@orbit.app")

        onNodeWithText("Member not found").assertIsDisplayed()
    }

    @Test
    fun theOwnerRemovesAMemberAfterConfirming() = runComposeUiTest {
        showMemberAs("ana@orbit.app", "cy@orbit.app")

        onNodeWithText("Remove Cy").performScrollTo().performClick()
        onNodeWithText("Remove Cy?").assertIsDisplayed()
        onNodeWithText("Remove").performClick()

        assertEquals(
            listOf("ana@orbit.app", "ben@orbit.app"),
            runBlocking { spaces.observeMembers("space-1").first().map { it.userId } },
        )
    }

    @Test
    fun goesBackOnceTheMemberIsRemoved() = runComposeUiTest {
        showMemberAs("ana@orbit.app", "cy@orbit.app")

        onNodeWithText("Remove Cy").performScrollTo().performClick()
        onNodeWithText("Remove").performClick()
        waitForIdle()

        assertEquals(1, wentBack)
    }

    @Test
    fun staysWhenTheRemovalFails() = runComposeUiTest {
        val offline = object : SpaceRepository by spaces {
            override suspend fun removeMember(spaceId: String, userId: String, displayName: String) =
                error("Could not reach the server")
        }
        showMemberAs("ana@orbit.app", "cy@orbit.app", offline)

        onNodeWithText("Remove Cy").performScrollTo().performClick()
        onNodeWithText("Remove").performClick()
        waitForIdle()

        assertEquals(0, wentBack)
    }

    @Test
    fun saysNotFoundAndStaysWhenSomeoneElseRemovesTheMember() = runComposeUiTest {
        showMemberAs("ana@orbit.app", "cy@orbit.app")

        runBlocking { spaces.removeMember("space-1", "cy@orbit.app", "Cy") }
        waitForIdle()

        onNodeWithText("Member not found").assertIsDisplayed()
        assertEquals(0, wentBack)
    }

    @Test
    fun cancellingTheRemovalKeepsTheMember() = runComposeUiTest {
        showMemberAs("ana@orbit.app", "cy@orbit.app")

        onNodeWithText("Remove Cy").performScrollTo().performClick()
        onNodeWithText("Cancel").performClick()

        assertEquals(3, runBlocking { spaces.observeMembers("space-1").first().size })
    }

    @Test
    fun anAdminRemovesAPlainMember() = runComposeUiTest {
        showMemberAs("ben@orbit.app", "cy@orbit.app")

        onNodeWithText("Remove Cy").performScrollTo().performClick()
        onNodeWithText("Remove").performClick()

        assertEquals(
            listOf("ana@orbit.app", "ben@orbit.app"),
            runBlocking { spaces.observeMembers("space-1").first().map { it.userId } },
        )
    }

    @Test
    fun aPlainMemberIsOfferedNoRemoval() = runComposeUiTest {
        showMemberAs("cy@orbit.app", "ben@orbit.app")

        onNodeWithText("Remove Ben").assertDoesNotExist()
    }

    @Test
    fun saysInTheDialogWhenTheRemovalFails() = runComposeUiTest {
        val offline = object : SpaceRepository by spaces {
            override suspend fun removeMember(spaceId: String, userId: String, displayName: String) =
                error("Could not reach the server")
        }
        showMemberAs("ana@orbit.app", "cy@orbit.app", offline)
        onNodeWithText("Remove Cy").performScrollTo().performClick()

        onNodeWithText("Remove").performClick()

        onNodeWithText("Could not remove them. Try again.").assertIsDisplayed()
        onNodeWithText("Remove Cy?").assertIsDisplayed()
        assertEquals(3, runBlocking { spaces.observeMembers("space-1").first().size })
    }

    @Test
    fun onlyYouSeeTheAwayRowOnYourOwnScreen() = runComposeUiTest {
        showMemberAs("cy@orbit.app", "ben@orbit.app")
        onNodeWithText("Not away").assertDoesNotExist()
    }

    @Test
    fun youMarkYourselfAwayFromTheSheetAndClearIt() = runComposeUiTest {
        showMemberAs("cy@orbit.app", "cy@orbit.app")
        onNodeWithText("Not away").assertIsDisplayed()

        onNodeWithText("Not away").performClick()
        onNodeWithText("Save").performClick()
        waitForIdle()

        onNodeWithText("Not away").assertDoesNotExist()
        assertEquals(true, runBlocking { spaces.observeMembers("space-1").first().single { it.userId == "cy@orbit.app" } }.awayUntil != null)

        onNodeWithText("Away").performClick()
        onNodeWithText("Clear away period").performClick()
        waitForIdle()

        onNodeWithText("Not away").assertIsDisplayed()
        assertEquals(null, runBlocking { spaces.observeMembers("space-1").first().single { it.userId == "cy@orbit.app" } }.awayUntil)
    }

    @Test
    fun theSheetOpensTheDatePickerAndGoesBack() = runComposeUiTest {
        showMemberAs("cy@orbit.app", "cy@orbit.app")

        onNodeWithText("Not away").performClick()
        onNodeWithText("First day").performClick()
        onNodeWithText("Pick a date").assertIsDisplayed()
        onNodeWithText("Choose").performScrollTo().performClick()
        waitForIdle()

        onNodeWithText("Last day").assertExists()
    }

    @Test
    fun saysInTheSheetWhenSavingTheAwayPeriodFails() = runComposeUiTest {
        val offline = object : SpaceRepository by spaces {
            override suspend fun setAway(spaceId: String, from: LocalDate, until: LocalDate) =
                error("Could not reach the server")
        }
        showMemberAs("cy@orbit.app", "cy@orbit.app", offline)

        onNodeWithText("Not away").performClick()
        onNodeWithText("Save").performClick()

        onNodeWithText("Could not save the away period. Try again.").assertIsDisplayed()
    }
}
