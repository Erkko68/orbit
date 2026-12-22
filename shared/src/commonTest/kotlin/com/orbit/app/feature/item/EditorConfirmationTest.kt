package com.orbit.app.feature.item

import androidx.lifecycle.ViewModelStore
import com.orbit.app.core.PlanDraft
import com.orbit.app.domain.model.*
import com.orbit.app.testing.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.*
import kotlinx.datetime.LocalDate
import kotlin.test.*
import kotlin.time.Duration.Companion.minutes

@OptIn(ExperimentalCoroutinesApi::class)
class EditorConfirmationTest {
    private val auth = InMemoryAuthRepository()
    private val items = InMemoryItemRepository(auth)
    private val spaces = FakeSpaceRepository.withMembers("ana" to Role.OWNER, "mika" to Role.MEMBER)
    private val store = ViewModelStore()
    private val original = Assignment.ToMembers(setOf("ana"))
    private val date = LocalDate(2099, 1, 1)

    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() {
        store.clear()
        Dispatchers.resetMain()
    }

    private suspend fun TestScope.model(
        id: String,
        repo: ControlledItemRepository = ControlledItemRepository(items)
    ): ItemViewModel {
        auth.signIn("ana", "secret")
        val model = ItemViewModel("space-1", id, "", repo, spaces, auth, PlanDraft())
        store.put("item", model)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.uiState.collect {} }
        model.uiState.first { it.loaded && it.members.isNotEmpty() }
        return model
    }

    private suspend fun create(): String {
        auth.signIn("ana", "secret")
        return items.create(
            "space-1", NewItem(
                "Bins", modules = ItemModules(
                    assignment = original,
                    schedule = Schedule(date),
                    effort = Effort(2),
                    reminder = Reminder(listOf(10.minutes)),
                    checklist = Checklist(listOf(ChecklistEntry("milk", "Milk"))),
                )
            )
        )
    }

    @Test
    fun whoStagesSeveralChoicesAndCancelReopensTheConfirmedValues() = runTest {
        val id = create()
        val repo = ControlledItemRepository(items)
        val model = model(id, repo)
        model.openMemberPicker()
        model.toggleAssignee("mika")
        assertEquals(setOf("ana", "mika"), model.uiState.value.pickingAssigneeIds)
        assertEquals(original, model.uiState.value.assignment)
        model.toggleRotation()
        model.moveInRotation("mika", later = false)
        model.giveTurn("mika")
        assertEquals(Assignment.Rotation(listOf("mika", "ana"), "mika"), model.uiState.value.pickingAssignment)
        assertTrue(repo.writes.isEmpty())
        model.dismissMemberPicker()
        model.openMemberPicker()
        assertEquals(original, model.uiState.value.pickingAssignment)
        model.toggleAssignee("mika")
        model.saveAssignment()
        assertFalse(model.uiState.value.pickingMember)
        assertEquals(Assignment.ToMembers(setOf("ana", "mika")), model.uiState.value.assignment)
        assertEquals(listOf("set:ASSIGNMENT"), repo.writes)
    }

    @Test
    fun whoDoesNothingWithoutAnOpenEditorAndUnchangedSaveWritesNothing() = runTest {
        val id = create()
        val repo = ControlledItemRepository(items)
        val model = model(id, repo)
        model.toggleAssignee("mika")
        model.toggleRotation()
        model.toggleAnyone()
        model.saveAssignment()
        assertEquals(original, model.uiState.value.assignment)
        model.openMemberPicker()
        model.saveAssignment()
        assertFalse(model.uiState.value.pickingMember)
        assertTrue(repo.writes.isEmpty())
    }

    @Test
    fun removingTheLastAssigneeIsOnlyConfirmedBySave() = runTest {
        val id = create()
        val repo = ControlledItemRepository(items)
        val model = model(id, repo)
        model.openMemberPicker()
        model.toggleAssignee("ana")
        assertNull(model.uiState.value.pickingAssignment)
        assertEquals(original, model.uiState.value.assignment)
        model.saveAssignment()
        assertNull(model.uiState.value.assignment)
        assertEquals(listOf("remove:ASSIGNMENT"), repo.writes)
    }

    @Test
    fun newTaskKeepsConfirmedDetailsOnlyInTheFormUntilCreate() = runTest {
        val model = model("")
        model.onTitleChange("Bins")
        model.openMemberPicker()
        model.toggleAnyone()
        model.saveAssignment()
        model.openEffort()
        model.onEffortMinutesChange(5)
        model.dismissEffort()
        assertNull(model.uiState.value.effort)
        assertEquals(Assignment.Anyone, model.uiState.value.assignment)
        model.openMemberPicker()
        model.toggleAssignee("mika")
        model.dismissMemberPicker()
        assertEquals(Assignment.Anyone, model.uiState.value.assignment)
        assertTrue(items.observeItems("space-1").first().isEmpty())
        model.create()
        assertEquals(Assignment.Anyone, items.observeItems("space-1").first().single().modules.assignment)
    }

    @Test
    fun everyEditorKeepsItsDraftDuringASaveAndAfterAFailure() = runTest {
        for (editor in Editor.entries) {
            val id = create()
            val gate = CompletableDeferred<Unit>()
            var fail = true
            val repo = ControlledItemRepository(items).apply {
                beforeWrite = { gate.await(); if (fail) error("Write failed") }
            }
            val model = model(id, repo)
            editor.open(model)
            editor.change(model)
            editor.save(model)
            assertTrue(model.uiState.value.submitting, editor.name)
            editor.save(model)
            editor.dismiss(model)
            editor.change(model)
            assertTrue(editor.isOpen(model.uiState.value), editor.name)
            assertEquals(1, repo.writes.size, editor.name)
            gate.complete(Unit)
            assertTrue(model.uiState.value.failed, editor.name)
            assertTrue(editor.isOpen(model.uiState.value), editor.name)
            fail = false
            editor.save(model)
            assertFalse(editor.isOpen(model.uiState.value), editor.name)
            assertFalse(model.uiState.value.failed, editor.name)
        }
    }

    @Test
    fun everyEditorCancelsUnconfirmedChangesAndReopensTheOriginal() = runTest {
        val id = create()
        val repo = ControlledItemRepository(items)
        val model = model(id, repo)
        for (editor in Editor.entries) {
            editor.open(model)
            val before = model.uiState.value
            editor.change(model)
            editor.dismiss(model)
            assertFalse(editor.isOpen(model.uiState.value), editor.name)
            editor.open(model)
            val reopened = model.uiState.value
            assertEquals(before.assignmentDraft, reopened.assignmentDraft)
            assertEquals(before.scheduleDraft, reopened.scheduleDraft)
            assertEquals(before.effortDraft, reopened.effortDraft)
            assertEquals(before.reminderDraft, reopened.reminderDraft)
            assertEquals(before.checklistDraft, reopened.checklistDraft)
            editor.dismiss(model)
        }
        assertTrue(repo.writes.isEmpty())
    }

    private enum class Editor {
        WHO, WHEN, EFFORT, REMINDER, CHECKLIST;

        fun open(model: ItemViewModel) = when (this) {
            WHO -> model.openMemberPicker()
            WHEN -> model.editSchedule()
            EFFORT -> model.openEffort()
            REMINDER -> model.openReminder()
            CHECKLIST -> model.editChecklistEntry("milk")
        }

        fun change(model: ItemViewModel) = when (this) {
            WHO -> model.toggleAnyone()
            WHEN -> model.onScheduleTimePicked(18, 30)
            EFFORT -> model.onEffortMinutesChange(5)
            REMINDER -> model.addReminderOffset(20.minutes)
            CHECKLIST -> model.onChecklistTextChange("Oat milk")
        }

        fun save(model: ItemViewModel) = when (this) {
            WHO -> model.saveAssignment()
            WHEN -> model.saveSchedule()
            EFFORT -> model.saveEffort()
            REMINDER -> model.saveReminder()
            CHECKLIST -> model.saveChecklistEntry()
        }

        fun dismiss(model: ItemViewModel) = when (this) {
            WHO -> model.dismissMemberPicker()
            WHEN -> model.dismissScheduleEditor()
            EFFORT -> model.dismissEffort()
            REMINDER -> model.dismissReminder()
            CHECKLIST -> model.dismissChecklistEditor()
        }

        fun isOpen(state: ItemUiState): Boolean = when (this) {
            WHO -> state.pickingMember
            WHEN -> state.scheduleDraft != null
            EFFORT -> state.editingEffort
            REMINDER -> state.editingReminder
            CHECKLIST -> state.checklistDraft.editing != null
        }
    }
}
