package com.orbit.app.domain.usecase

import com.orbit.app.domain.model.Assignment
import com.orbit.app.domain.model.Effort
import com.orbit.app.domain.model.Item
import com.orbit.app.domain.model.ItemModules
import com.orbit.app.domain.model.ItemStatus
import com.orbit.app.domain.model.Member
import com.orbit.app.domain.model.NewItem
import com.orbit.app.domain.model.Proposal
import com.orbit.app.domain.model.Recurrence
import com.orbit.app.domain.model.Reminder
import com.orbit.app.domain.model.ReminderRepeat
import com.orbit.app.domain.model.Role
import com.orbit.app.domain.model.Schedule
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

class CheckPlanTest {
    private val monday = LocalDate(2026, 12, 7)
    private val sunday = LocalDate(2026, 12, 13)
    private val nextMonday = LocalDate(2026, 12, 14)
    private val members = listOf("ana", "ben", "cam").map { Member(it, it, null, Role.MEMBER) }
    private fun proposal(id: String, minutes: Int? = null, who: Set<String> = setOf("ana"), day: LocalDate = monday) =
        Proposal(
            id, NewItem(
                id, modules = ItemModules(
                    schedule = Schedule(day), assignment = Assignment.ToMembers(who), effort = minutes?.let(::Effort),
                )
            )
        )

    private fun existing(proposal: Proposal, status: ItemStatus = ItemStatus.Open) = Item(
        proposal.id,
        proposal.item.title,
        proposal.item.description,
        status,
        "ana",
        Instant.DISTANT_PAST,
        proposal.item.modules,
    )

    @Test
    fun emptyOrSingleMemberPlansHaveNoOverload() {
        assertTrue(checkPlan(emptyList(), emptyList(), members).isEmpty())
        assertTrue(checkPlan(listOf(proposal("a", 100)), emptyList(), members.take(1)).getValue("a").isEmpty())
    }

    @Test
    fun overloadNeedsBothTheRatioAndAnHourGap() {
        val tooSmall = listOf(proposal("a", 40))
        assertTrue(checkPlan(tooSmall, emptyList(), members).getValue("a").isEmpty())
        val atBoundary = listOf(proposal("a", 100), proposal("b", 40, setOf("ben")), proposal("c", 40, setOf("cam")))
        assertEquals(
            listOf(PlanWarning.Overloaded("ana", monday)),
            checkPlan(atBoundary, emptyList(), members).getValue("a")
        )
        val belowRatio = listOf(proposal("a", 100), proposal("b", 60, setOf("ben")), proposal("c", 60, setOf("cam")))
        assertTrue(checkPlan(belowRatio, emptyList(), members).getValue("a").isEmpty())
    }

    @Test
    fun mondayAndSundayShareAWeekButNextMondayDoesNot() {
        val plan = listOf(proposal("a", 40), proposal("b", 40, day = sunday), proposal("c", 40, day = nextMonday))
        val result = checkPlan(plan, emptyList(), members)
        assertEquals(listOf(PlanWarning.Overloaded("ana", monday)), result.getValue("b"))
        assertTrue(result.getValue("c").isEmpty())
    }

    @Test
    fun existingOpenWorkCountsButCompletedWorkDoesNot() {
        val a = proposal("a", 40)
        val b = proposal("b", 40)
        assertEquals(
            listOf(PlanWarning.Overloaded("ana", monday)),
            checkPlan(listOf(a), listOf(existing(b)), members).getValue("a")
        )
        assertTrue(
            checkPlan(
                listOf(a),
                listOf(existing(b, ItemStatus.Done("ana", Instant.DISTANT_PAST))),
                members
            ).getValue("a").isEmpty()
        )
    }

    @Test
    fun sharedWorkIsSplitAndMissingEffortOrAssigneesIsNotGuessed() {
        val shared = proposal("shared", 100, setOf("ana", "ben"))
        val anyone = proposal("anyone", 100, emptySet())
        val missing = proposal("missing")
        assertTrue(checkPlan(listOf(shared, anyone, missing), emptyList(), members).values.flatten().isEmpty())
    }

    @Test
    fun dailyRecurrencesCountEachDeadlineAndRespectUntil() {
        val one = proposal(
            "a",
            20
        ).let { it.copy(item = it.item.copy(modules = it.item.modules.copy(recurrence = Recurrence.Days(1, sunday)))) }
        assertEquals(
            listOf(PlanWarning.Overloaded("ana", monday)),
            checkPlan(listOf(one), emptyList(), members).getValue("a")
        )
        val short =
            one.copy(item = one.item.copy(modules = one.item.modules.copy(recurrence = Recurrence.Days(1, monday))))
        assertTrue(checkPlan(listOf(short), emptyList(), members).getValue("a").isEmpty())
    }

    @Test
    fun windowsCountOnceOnTheirDeadlineNotOnEveryOverlappingDay() {
        val window = proposal(
            "a",
            40
        ).let {
            it.copy(
                item = it.item.copy(
                    modules = it.item.modules.copy(
                        schedule = Schedule(
                            monday,
                            endDate = sunday
                        )
                    )
                )
            )
        }
        assertTrue(checkPlan(listOf(window), emptyList(), members).getValue("a").isEmpty())
    }

    @Test
    fun anOlderRecurringAnchorStillContributesInAProposalsWeek() {
        val old = proposal("old", 20, day = LocalDate(2026, 11, 1)).let {
            it.copy(item = it.item.copy(modules = it.item.modules.copy(recurrence = Recurrence.Days(1))))
        }
        assertEquals(
            listOf(PlanWarning.Overloaded("ana", monday)),
            checkPlan(listOf(proposal("a", 20)), listOf(existing(old)), members).getValue("a")
        )
    }

    @Test
    fun duplicateTitlesIgnoreCaseAndWhitespaceButSchedulesIncludeRecurrence() {
        val a = proposal("a")
        val b = a.copy(id = "b", item = a.item.copy(title = "  A  "))
        assertEquals(listOf(PlanWarning.Duplicate), checkPlan(listOf(a, b), emptyList(), members).getValue("a"))
        val repeats = b.copy(item = b.item.copy(modules = b.item.modules.copy(recurrence = Recurrence.Days(1))))
        assertTrue(checkPlan(listOf(a, repeats), emptyList(), members).getValue("a").isEmpty())
    }

    @Test
    fun differentTimesAndDifferentDatesAreNotDuplicates() {
        val a = proposal("a")
        val b = a.copy(
            id = "b",
            item = a.item.copy(modules = a.item.modules.copy(schedule = Schedule(monday, time = LocalTime(12, 0))))
        )
        val c = a.copy(id = "c", item = a.item.copy(modules = a.item.modules.copy(schedule = Schedule(nextMonday))))
        assertTrue(checkPlan(listOf(a, b, c), emptyList(), members).values.flatten().isEmpty())
    }

    @Test
    fun duplicateExistingItemsAreFlaggedAndUndatedDuplicatesAreIncluded() {
        val a = Proposal("a", NewItem("Wash   dishes"))
        val b = Proposal("b", NewItem("wash dishes"))
        assertEquals(listOf(PlanWarning.Duplicate), checkPlan(listOf(a), listOf(existing(b)), members).getValue("a"))
        assertTrue(
            checkPlan(
                listOf(a),
                listOf(existing(b, ItemStatus.Done("ana", Instant.DISTANT_PAST))),
                members
            ).getValue("a").isEmpty()
        )
    }

    @Test
    fun negativeAdvancesWarnButHourlyAndDailyRepeatsAreValid() {
        val modules = ItemModules(schedule = Schedule(monday), reminder = Reminder(listOf((-1).minutes)))
        assertEquals(listOf(PlanWarning.ReminderAfterDate), scheduleWarnings(modules, members))
        ReminderRepeat.entries.forEach { repeat ->
            assertTrue(scheduleWarnings(modules.copy(reminder = Reminder(emptyList(), repeat)), members).isEmpty())
        }
    }

    @Test
    fun rotationWarnsOnlyWhenEveryRemainingParticipantIsAwayOnTheDeadline() {
        val modules = ItemModules(
            schedule = Schedule(monday),
            assignment = Assignment.Rotation(listOf("ana", "ben", "departed"), "ana")
        )
        val away = members.map { it.copy(awayFrom = monday, awayUntil = sunday) }
        assertEquals(listOf(PlanWarning.NobodyAvailable), scheduleWarnings(modules, away))
        assertTrue(
            scheduleWarnings(
                modules,
                away.map { if (it.userId == "ben") it.copy(awayFrom = null, awayUntil = null) else it }).isEmpty()
        )
        assertTrue(scheduleWarnings(modules.copy(schedule = Schedule(nextMonday)), away).isEmpty())
        assertTrue(scheduleWarnings(modules.copy(schedule = null), away).isEmpty())
        assertTrue(scheduleWarnings(modules, emptyList()).isEmpty())
    }

    @Test
    fun invalidRecurrenceCannotCrashAdvisoryChecks() {
        val a = proposal(
            "a",
            5
        ).let { it.copy(item = it.item.copy(modules = it.item.modules.copy(recurrence = Recurrence.Days(0)))) }
        assertTrue(checkPlan(listOf(a), emptyList(), members).getValue("a").isEmpty())
    }
}
