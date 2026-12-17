package com.orbit.app.data.mapper

import com.orbit.app.domain.model.Assignment
import com.orbit.app.domain.model.AssignmentRecord
import com.orbit.app.domain.model.Checklist
import com.orbit.app.domain.model.ChecklistEntry
import com.orbit.app.domain.model.Cost
import com.orbit.app.domain.model.Effort
import com.orbit.app.domain.model.Item
import com.orbit.app.domain.model.ItemModules
import com.orbit.app.domain.model.ItemStatus
import com.orbit.app.domain.model.ModuleType
import com.orbit.app.domain.model.NewItem
import com.orbit.app.domain.model.Recurrence
import com.orbit.app.domain.model.Reminder
import com.orbit.app.domain.model.ReminderRepeat
import com.orbit.app.domain.model.Schedule
import dev.gitlive.firebase.firestore.Timestamp
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

class ItemMapperTest {
    @Test
    fun reminderRepeatRoundTripsAndOldOrUnknownValuesDoNotRepeat() {
        for (repeat in ReminderRepeat.entries) {
            val reminder = Reminder(listOf(10.minutes, 60.minutes), repeat)
            val stored = storedModules(ItemModules(reminder = reminder))
            assertEquals(reminder, mapItem("item", stored)?.modules?.reminder)
        }
        for (repeat in listOf(null, "unknown")) {
            val stored = this.stored.copy(modules = ModulesDocument(reminder = ReminderDocument(listOf(10), repeat)))
            assertEquals(Reminder(listOf(10.minutes)), mapItem("item", stored)?.modules?.reminder)
        }
    }

    @Test
    fun effortIsOptionalRoundTripsAndSkipsMalformedValues() {
        val base = StoredItem(title = "Bins", status = "open", createdBy = "a", createdAt = Instant.fromEpochSeconds(1))
        assertNull(mapItem("item", base)?.modules?.effort)
        val document = itemDocument("space", NewItem("Bins", modules = ItemModules(effort = Effort(4))), "a")
        assertEquals(4, document.modules.effort?.minutes)
        assertEquals(Effort(4), mapItem("item", base.copy(modules = document.modules))?.modules?.effort)
        for (invalid in listOf(0, 99 * 60 + 100)) {
            assertNull(
                mapItem(
                    "item",
                    base.copy(modules = ModulesDocument(effort = EffortDocument(invalid)))
                )?.modules?.effort
            )
        }
        assertEquals(true, mapItem("item", base.copy(effortRecorded = true))?.effortRecorded)
    }

    private val createdAt = Instant.fromEpochSeconds(1_760_000_000)

    private val stored = StoredItem(title = "Buy milk", status = "open", createdBy = "ana", createdAt = createdAt)

    private val modules = ItemModules(
        schedule = Schedule(LocalDate(2026, 10, 9), time = LocalTime(20, 0), duration = 90.minutes),
        recurrence = Recurrence.Weeks(2, setOf(DayOfWeek.FRIDAY, DayOfWeek.MONDAY), until = LocalDate(2027, 1, 1)),
        assignment = Assignment.ToMembers(setOf("ben")),
        checklist = Checklist(
            listOf(ChecklistEntry("e2", "Milk", quantity = 2, order = 0), ChecklistEntry("e1", "Bread", true, order = 1)),
        ),
        reminder = Reminder(listOf(30.minutes)),
        cost = Cost("ana", mapOf("ana" to 700L, "ben" to 300L), mapOf("ana" to false, "ben" to true)),
    )

    /** What a document written for [modules] reads back as. */
    private fun storedModules(modules: ItemModules): StoredItem {
        val document = itemDocument("space-1", NewItem("Buy milk", modules = modules), "ana").modules
        return stored.copy(
            moduleKeys = modules.all.map { moduleKey(it.type) }.toSet(),
            modules = document,
        )
    }

    @Test
    fun aNewItemIsOpenAndMadeByItsCreator() {
        val document = itemDocument("space-1", NewItem("Buy milk", "Semi-skimmed"), "ana")

        assertEquals("space-1", document.spaceId)
        assertEquals("Buy milk", document.title)
        assertEquals("Semi-skimmed", document.description)
        assertEquals("open", document.status)
        assertEquals("ana", document.createdBy)
        assertEquals(Timestamp.ServerTimestamp, document.createdAt)
        assertNull(document.modules.schedule)
    }

    @Test
    fun writesEachModuleInTheStoredShape() {
        val document = itemDocument("space-1", NewItem("Buy milk", modules = modules), "ana").modules

        val schedule = document.schedule!!
        assertEquals("2026-10-09", schedule.date)
        assertEquals("20:00", schedule.time)
        assertNull(schedule.endDate)
        assertEquals(90, schedule.durationMinutes)
        assertEquals("member", document.assignment!!.mode)
        assertEquals(listOf("ben"), document.assignment.assigneeIds)
        val milk = document.checklist!!.entries.getValue("e2")
        assertEquals(listOf("Milk", false, 2, 0), listOf(milk.text, milk.checked, milk.quantity, milk.order))
        assertEquals(1, document.checklist.entries.getValue("e1").order)
        assertEquals(listOf(30), document.reminder!!.offsetsMinutes)
        val recurrence = document.recurrence!!
        assertEquals(listOf("week", 2, listOf(1, 5), null, "2027-01-01"), recurrence.run { listOf(unit, every, weekdays, dayOfMonth, until) })
    }

    @Test
    fun everyRecurrenceReadsBackAsWritten() {
        val recurrences = listOf(Recurrence.Days(3), Recurrence.Weeks(1, setOf(DayOfWeek.SUNDAY)), Recurrence.Months(1, 31))

        val read = recurrences.map {
            mapItem("item-1", storedModules(ItemModules(recurrence = it)))?.modules?.recurrence
        }

        assertEquals(recurrences, read)
    }

    @Test
    fun aRecurrenceThatCannotRepeatIsSkipped() {
        val malformed = listOf(
            RecurrenceDocument("day", every = 0),
            RecurrenceDocument("week", every = 1),
            RecurrenceDocument("week", every = 1, weekdays = listOf(8)),
            RecurrenceDocument("month", every = 1),
            RecurrenceDocument("month", every = 1, dayOfMonth = 32),
            RecurrenceDocument("day", every = 1, until = "someday"),
            RecurrenceDocument("year", every = 1),
        )

        val read = malformed.map { mapItem("item-1", stored.copy(modules = ModulesDocument(recurrence = it)))?.modules }

        assertEquals(List(malformed.size) { ItemModules() }, read)
    }

    @Test
    fun everyModuleReadsBackAsWritten() {
        val item = mapItem("item-1", storedModules(modules))

        assertEquals(modules, item?.modules)
    }

    @Test
    fun theChargedOccurrenceReadsBackAndAnOlderItemHasNone() {
        assertEquals("expense-1", mapItem("item-1", stored.copy(costExpenseId = "expense-1"))?.costExpenseId)
        assertNull(mapItem("item-1", stored)?.costExpenseId)
    }

    @Test
    fun everyAssignmentModeReadsBackAsWritten() {
        val assignments = listOf(
            Assignment.ToMembers(setOf("ben", "ana")),
            Assignment.Anyone,
            Assignment.Rotation(listOf("ana", "ben", "cy"), current = "ben"),
        )

        val read = assignments.map {
            mapItem("item-1", storedModules(ItemModules(assignment = it)))?.modules?.assignment
        }

        assertEquals(assignments, read)
    }

    @Test
    fun aRotationIsStoredWithItsOrderAndTheOneMemberWhoseTurnItIs() {
        val document = assignmentDocument(Assignment.Rotation(listOf("ana", "ben"), current = "ben"))

        assertEquals("rotation", document.mode)
        assertEquals(listOf("ben"), document.assigneeIds)
        assertEquals(listOf("ana", "ben"), document.rotation)
    }

    @Test
    fun aFairRotationReadsBackAsWrittenAndOlderRotationsDefaultToRoundRobin() {
        val rotation = Assignment.Rotation(listOf("ana", "ben"), current = "ben", fair = true)
        val document = assignmentDocument(rotation)

        assertEquals(true, document.fair)
        assertEquals(rotation, assignmentOf(document))
        assertEquals(rotation.copy(fair = false), assignmentOf(
            AssignmentDocument("rotation", assigneeIds = listOf("ben"), rotation = rotation.order),
        ))
    }

    @Test
    fun whoAssignedAnItemAndHowItWasAnsweredAreStoredWithItsAssignmentAndReadBack() {
        val record = AssignmentRecord("ana", acceptedBy = setOf("ben"), declinedBy = setOf("cy"))
        val document = assignmentDocument(Assignment.ToMembers(setOf("ben")), record)
        val item = mapItem(
            "item-1",
            stored.copy(moduleKeys = setOf("assignment"), modules = ModulesDocument(assignment = document)),
        )

        assertEquals("ana", document.assignedBy)
        assertEquals(listOf("ben"), document.acceptedBy)
        assertEquals(record, item?.assignmentRecord)
    }

    @Test
    fun anAssignmentWithoutAnswersStoresNoEmptyLists() {
        val document = assignmentDocument(Assignment.Anyone, AssignmentRecord("ana"))

        assertEquals("ana", document.assignedBy)
        assertNull(document.acceptedBy)
        assertNull(document.declinedBy)
        assertEquals(AssignmentRecord(), mapItem("item-1", stored)?.assignmentRecord)
    }

    @Test
    fun aNewItemRecordsItsCreatorAsWhoAssignedIt() {
        val item = NewItem("Bins", modules = ItemModules(assignment = Assignment.ToMembers(setOf("ben"))))

        assertEquals("ana", itemDocument("space", item, "ana").modules.assignment?.assignedBy)
    }

    @Test
    fun aRotationThatDoesNotHoldTogetherReadsAsTheMemberWhoseTurnItIs() {
        val broken = stored.copy(
            moduleKeys = setOf("assignment"),
            modules = ModulesDocument(
                assignment = AssignmentDocument("rotation", assigneeIds = listOf("ben"), rotation = listOf("ana")),
            ),
        )

        assertEquals(Assignment.ToMembers(setOf("ben")), mapItem("item-1", broken)?.modules?.assignment)
    }

    @Test
    fun aWindowReadsBackWithItsEndDate() {
        val window = ItemModules(schedule = Schedule(LocalDate(2026, 10, 9), endDate = LocalDate(2026, 10, 12)))

        assertEquals(window, mapItem("item-1", storedModules(window))?.modules)
    }

    @Test
    fun mapsTheCoreFields() {
        val item = mapItem("item-1", stored.copy(description = "Semi-skimmed"))

        assertEquals(Item("item-1", "Buy milk", "Semi-skimmed", ItemStatus.Open, "ana", createdAt), item)
    }

    @Test
    fun theRetiredDetailsReadAsTheEndOfTheDescription() {
        assertEquals("Semi-skimmed\n\nThe blue one", mapItem("i", stored.copy(description = "Semi-skimmed", details = "The blue one"))?.description)
        assertEquals("The blue one", mapItem("i", stored.copy(details = "The blue one"))?.description)
        assertEquals(null, mapItem("i", stored.copy(description = " ", details = ""))?.description)
    }

    @Test
    fun aDoneItemCarriesWhoCompletedItAndWhen() {
        val doneAt = Instant.fromEpochSeconds(1_760_000_600)

        val item = mapItem("item-1", stored.copy(status = "done", completedBy = "ben", completedAt = doneAt))

        assertEquals(ItemStatus.Done("ben", doneAt), item?.status)
    }

    @Test
    fun aDoneWithoutItsCompleterOrAnUnknownStatusReadsAsOpen() {
        val statuses =
            listOf(stored.copy(status = "done"), stored.copy(status = "archived"), stored.copy(status = null))

        assertEquals(List(3) { ItemStatus.Open }, statuses.map { mapItem("item-1", it)?.status })
    }

    @Test
    fun skipsAnItemWithoutATitleCreatorOrCreationTime() {
        val malformed = listOf(stored.copy(title = null), stored.copy(createdBy = null), stored.copy(createdAt = null))

        assertEquals(listOf(null, null, null), malformed.map { mapItem("item-1", it) })
    }

    @Test
    fun whatANewerBuildWroteIsSkippedAndTheRestStillReads() {
        val newer = stored.copy(
            moduleKeys = setOf("schedule", "assignment", "cost"),
            modules = ModulesDocument(
                schedule = ScheduleDocument("2026-10-09"),
                assignment = AssignmentDocument("relay", assigneeId = "ben"),
            ),
        )

        val item = mapItem("item-1", newer)

        assertEquals(ItemModules(schedule = Schedule(LocalDate(2026, 10, 9))), item?.modules)
    }

    @Test
    fun skipsAMalformedModuleAndKeepsTheOthers() {
        val broken = stored.copy(
            moduleKeys = setOf(moduleKey(ModuleType.SCHEDULE), moduleKey(ModuleType.ASSIGNMENT)),
            modules = ModulesDocument(
                schedule = ScheduleDocument("next friday"),
                assignment = AssignmentDocument("member"),
            ),
        )

        assertEquals(ItemModules(), mapItem("item-1", broken)?.modules)
    }

    @Test
    fun aTickOnARemovedEntryIsSkippedAndEntriesFollowTheirOrder() {
        val checklist = ChecklistDocument(
            mapOf(
                "late" to EntryDocument("Bread", checked = null, order = null),
                "ticked" to EntryDocument(text = null, checked = true, order = null),
                "first" to EntryDocument("Milk", checked = true, order = 0),
            ),
        )

        val item = mapItem("item-1", stored.copy(modules = ModulesDocument(checklist = checklist)))

        assertEquals(
            Checklist(listOf(ChecklistEntry("first", "Milk", checked = true, order = 0), ChecklistEntry("late", "Bread"))),
            item?.modules?.checklist,
        )
    }

    @Test
    fun entriesWithTheSameOrderHaveAStableIdOrder() {
        val checklist = ChecklistDocument(
            mapOf(
                "z" to EntryDocument("Last", checked = false, order = 2),
                "a" to EntryDocument("First", checked = false, order = 2),
            ),
        )
        val item = mapItem("item-1", stored.copy(modules = ModulesDocument(checklist = checklist)))

        assertEquals(listOf("a", "z"), item?.modules?.checklist?.entries?.map { it.id })
    }
}
