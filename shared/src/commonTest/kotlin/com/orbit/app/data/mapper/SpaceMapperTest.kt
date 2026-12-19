package com.orbit.app.data.mapper

import com.orbit.app.domain.model.Member
import com.orbit.app.domain.model.NotificationKind
import com.orbit.app.domain.model.Permissions
import com.orbit.app.domain.model.Role
import com.orbit.app.domain.model.Space
import dev.gitlive.firebase.firestore.Timestamp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SpaceMapperTest {
    @Test
    fun theNamesOfThoseWhoLeftAreKept() {
        val former = mapOf("eve" to "Eve")
        val space = mapSpace(
            "space-1",
            StoredSpace(name = "Flat 4B", accent = 1, memberIds = listOf("ana"), formerMembers = former),
        )

        assertEquals(former, space?.formerMembers)
    }

    @Test
    fun mapsASpaceFromItsFields() {
        val space = mapSpace("space-1", StoredSpace(name = "Flat 4B", accent = 2, memberIds = listOf("ana", "ben")))

        assertEquals(Space("space-1", "Flat 4B", accent = 2, memberIds = listOf("ana", "ben")), space)
    }

    @Test
    fun fillsInWhatAnOlderOrOfflineSpaceLacks() {
        val space = mapSpace(
            "space-1",
            StoredSpace(name = "Flat 4B", accent = null, memberIds = null, formerMembers = null),
        )

        assertEquals(Space("space-1", "Flat 4B", accent = 0, memberIds = emptyList()), space)
    }

    @Test
    fun aMissingPermissionKeepsItsDefault() {
        val space = mapSpace(
            "space-1",
            StoredSpace(name = "Flat 4B", accent = 0, memberIds = null, permissions = mapOf("plan" to false)),
        )

        assertEquals(Permissions(plan = false, expenses = true, invite = false), space?.permissions)
    }

    @Test
    fun skipsASpaceWithoutAName() {
        assertNull(mapSpace("space-1", StoredSpace(name = null, accent = 1, memberIds = listOf("ana"))))
    }

    @Test
    fun mapsAMemberFromItsFields() {
        val photo = "https://orbit.app/ana.png"
        val member = mapMember("ana", displayName = "Ana López", photoUrl = photo, role = "admin")

        assertEquals(Member("ana", "Ana López", photo, Role.ADMIN), member)
    }

    @Test
    fun mapsEveryRoleAndGivesAnUnknownOneTheLeastPrivilege() {
        val stored = listOf("owner", "admin", "member", "moderator", null)

        val roles = stored.map { mapMember("ana", "Ana", photoUrl = null, role = it).role }

        assertEquals(listOf(Role.OWNER, Role.ADMIN, Role.MEMBER, Role.MEMBER, Role.MEMBER), roles)
    }

    @Test
    fun aMemberWhoNeverTouchedTheSwitchesGetsEveryNotice() {
        val member = mapMember("ana", "Ana", photoUrl = null, role = "member")

        assertTrue(member.notifyChanges)
        assertTrue(member.notifyAssignments)
    }

    @Test
    fun aNoticeTurnedOffIsTheOnlyOneOff() {
        val stored = mapOf(NotificationKind.CHANGES to false, NotificationKind.ASSIGNMENTS to true)
        val member = mapMember("ana", "Ana", photoUrl = null, role = "member", notifications = stored)

        assertFalse(member.notifyChanges)
        assertTrue(member.notifyAssignments)
    }

    @Test
    fun onlyAnExplicitFalseTurnsANoticeOff() {
        val stored = mapOf(NotificationKind.CHANGES to null, NotificationKind.ASSIGNMENTS to false)
        val member = mapMember("ana", "Ana", photoUrl = null, role = "member", notifications = stored)

        assertTrue(member.notifyChanges)
        assertFalse(member.notifyAssignments)
    }

    @Test
    fun eachNoticeIsStoredInItsOwnField() {
        assertEquals("notifyChanges", notificationField(NotificationKind.CHANGES))
        assertEquals("notifyAssignments", notificationField(NotificationKind.ASSIGNMENTS))
    }

    @Test
    fun aSpaceFromBeforeCurrenciesCountsInEuros() {
        assertEquals("EUR", mapSpace("flat", StoredSpace("Flat 4B", 0, listOf("ana")))?.currency)
        assertEquals("JPY", mapSpace("flat", StoredSpace("Flat 4B", 0, listOf("ana"), currency = "JPY"))?.currency)
    }

    @Test
    fun aMemberWithoutAProfileCopyHasNoNameAndNoPhoto() {
        val member = mapMember("ana", displayName = null, photoUrl = null, role = "member")

        assertEquals("", member.displayName)
        assertNull(member.photoUrl)
    }

    @Test
    fun aNewSpaceHasItsCreatorAsTheOnlyMember() {
        val document = spaceDocument("Flat 4B", accent = 3, currency = "JPY", creatorId = "ana")

        assertEquals("Flat 4B", document.name)
        assertEquals(3, document.accent)
        assertEquals("JPY", document.currency)
        assertEquals(listOf("ana"), document.memberIds)
        assertEquals("ana", document.createdBy)
        assertEquals(Timestamp.ServerTimestamp, document.createdAt)
    }

    @Test
    fun theCreatorsMembershipIsTheOwnerWithTheirProfileCopy() {
        val withPhoto = ownerMemberDocument("Ana", "https://orbit.app/ana.png")
        val withoutPhoto = ownerMemberDocument("Ana", null)

        assertEquals("owner", withPhoto.role)
        assertEquals("Ana", withPhoto.displayName)
        assertEquals("https://orbit.app/ana.png", withPhoto.photoUrl)
        assertEquals(Timestamp.ServerTimestamp, withPhoto.joinedAt)
        assertNull(withoutPhoto.photoUrl)
        assertEquals("owner", withoutPhoto.role)
    }

    @Test
    fun writesEveryRoleAsTheLowercaseNameTheRulesExpect() {
        assertEquals("owner", roleValue(Role.OWNER))
        assertEquals("admin", roleValue(Role.ADMIN))
        assertEquals("member", roleValue(Role.MEMBER))
    }

    @Test
    fun aMemberWhoJoinsIsAPlainMemberNamingTheInvitationThatLetThemIn() {
        val member = joiningMemberDocument("Ben", photoUrl = null, code = "ABCD2345")

        assertEquals("member", member.role)
        assertEquals("Ben", member.displayName)
        assertEquals("ABCD2345", member.invitationCode)
        assertNull(member.photoUrl)
    }

    @Test
    fun theOwnerOfANewSpaceNamesNoInvitation() {
        assertNull(ownerMemberDocument("Ana", photoUrl = null).invitationCode)
    }
}
