package com.orbit.app.feature.item.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.orbit.app.core.designsystem.component.OrbitActionRow
import com.orbit.app.core.designsystem.component.OrbitAddRow
import com.orbit.app.core.designsystem.component.OrbitButton
import com.orbit.app.core.designsystem.component.OrbitColorHeader
import com.orbit.app.core.designsystem.component.OrbitDetailsField
import com.orbit.app.core.designsystem.component.OrbitEmptyState
import com.orbit.app.core.designsystem.component.OrbitEntryRow
import com.orbit.app.core.designsystem.component.OrbitErrorState
import com.orbit.app.core.designsystem.component.OrbitErrorText
import com.orbit.app.core.designsystem.component.OrbitFaceStack
import com.orbit.app.core.designsystem.component.OrbitIconButton
import com.orbit.app.core.designsystem.component.OrbitLoadingState
import com.orbit.app.core.designsystem.component.OrbitScreen
import com.orbit.app.core.designsystem.component.OrbitSectionHeader
import com.orbit.app.core.designsystem.component.OrbitTonalButton
import com.orbit.app.core.designsystem.component.OrbitTopBar
import com.orbit.app.core.designsystem.component.OrbitWarningText
import com.orbit.app.core.designsystem.component.orbitGroup
import com.orbit.app.core.designsystem.component.orbitItem
import com.orbit.app.core.designsystem.theme.OrbitShape
import com.orbit.app.core.designsystem.theme.OrbitSpacing
import com.orbit.app.core.formatMoney
import com.orbit.app.core.notification.permission.RequireNotificationPermission
import com.orbit.app.domain.model.ChecklistEntry
import com.orbit.app.domain.model.ContextualTip
import com.orbit.app.feature.contextualtip.ContextualTipCard
import com.orbit.app.feature.item.ItemUiState
import com.orbit.app.feature.item.ItemViewModel
import com.orbit.app.feature.item.history.ItemHistory
import orbit.shared.generated.resources.Res
import orbit.shared.generated.resources.checklist_add_expense
import orbit.shared.generated.resources.checklist_check_entry
import orbit.shared.generated.resources.checklist_uncheck_entry
import orbit.shared.generated.resources.cost_invalid
import orbit.shared.generated.resources.effort_add
import orbit.shared.generated.resources.effort_points
import orbit.shared.generated.resources.effort_title
import orbit.shared.generated.resources.ic_arrow_back
import orbit.shared.generated.resources.ic_delete
import orbit.shared.generated.resources.ic_event
import orbit.shared.generated.resources.ic_group
import orbit.shared.generated.resources.ic_notifications
import orbit.shared.generated.resources.ic_wallet
import orbit.shared.generated.resources.ic_zap
import orbit.shared.generated.resources.item_action_failed
import orbit.shared.generated.resources.item_add_cost
import orbit.shared.generated.resources.item_add_date
import orbit.shared.generated.resources.item_add_reminder
import orbit.shared.generated.resources.item_back
import orbit.shared.generated.resources.item_checklist
import orbit.shared.generated.resources.item_complete
import orbit.shared.generated.resources.item_cost
import orbit.shared.generated.resources.item_create
import orbit.shared.generated.resources.item_delete
import orbit.shared.generated.resources.item_description
import orbit.shared.generated.resources.item_load_failed
import orbit.shared.generated.resources.item_load_failed_body
import orbit.shared.generated.resources.item_loading
import orbit.shared.generated.resources.item_name
import orbit.shared.generated.resources.item_name_placeholder
import orbit.shared.generated.resources.item_not_found
import orbit.shared.generated.resources.item_not_found_body
import orbit.shared.generated.resources.item_reminder
import orbit.shared.generated.resources.item_reopen
import orbit.shared.generated.resources.item_when
import orbit.shared.generated.resources.item_who
import orbit.shared.generated.resources.item_who_declined
import orbit.shared.generated.resources.item_who_empty
import orbit.shared.generated.resources.item_who_rotation
import orbit.shared.generated.resources.list_add_entry
import orbit.shared.generated.resources.module_assignment_anyone
import orbit.shared.generated.resources.module_checklist_quantity
import orbit.shared.generated.resources.plan_done
import orbit.shared.generated.resources.retry
import orbit.shared.generated.resources.space_item_entry_count
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

private const val ADD_ENTRY = "add-entry"

/** The rows that say who has the item, when it is due, when to remind and what completing it costs. */
private enum class ItemRow { WHO, WHEN, REMINDER, COST, EFFORT }

/**
 * One item, the same form for all of them: a colour block with its name typed in place, who has it, when and the
 * reminder, the description, the checklist with its add row last, and the history. One button stays at the bottom: Create on a new
 * item, which writes nothing until then, and Mark done or Reopen on a written one without entries, since a checklist
 * finishes by itself (ADR 0008). A written item saves each change as it is made. An empty [itemId] is a new item, and
 * a [proposalId] a proposal of the assistant's plan, whose Done hands it back to the review board (#75). A new item
 * starts on [date], an ISO day, when it has one (#332).
 */
@Composable
fun ItemScreen(
    spaceId: String,
    itemId: String,
    onBack: () -> Unit,
    proposalId: String = "",
    date: String = "",
    quickAdd: Boolean = false,
    viewModel: ItemViewModel = koinViewModel { parametersOf(spaceId, itemId, proposalId, date, quickAdd) },
    onOpenCost: (draftCost: String) -> Unit = {},
    plannedCost: String = "",
    onPlannedCostTaken: () -> Unit = {},
    onAddExpense: () -> Unit = {},
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    // What the expense screen planned for a new item, kept with the rest of it until Create.
    LaunchedEffect(plannedCost) {
        if (plannedCost.isNotEmpty()) {
            viewModel.planCost(plannedCost)
            onPlannedCostTaken()
        }
    }
    LaunchedEffect(state.deleted, state.created) {
        if (state.deleted || state.created) onBack()
    }
    // Every way out keeps what was typed on a written item, the swipe back included.
    DisposableEffect(viewModel) {
        onDispose { viewModel.saveDrafts() }
    }
    OrbitScreen(
        topBar = {
            if (state.loaded) {
                ItemHeader(state, viewModel, onBack)
            } else {
                OrbitTopBar(
                    title = state.spaceName.orEmpty(),
                    navigationIcon = {
                        OrbitIconButton(
                            Res.drawable.ic_arrow_back,
                            stringResource(Res.string.item_back),
                            onBack
                        )
                    },
                )
            }
        },
        primaryAction = primaryAction(state, viewModel),
        collapsingTopBar = true,
        list = { itemBody(state, viewModel, spaceId, itemId, onOpenCost, onAddExpense) },
    )
    state.scheduleDraft?.let { editor -> ScheduleEditorSheet(editor, state, viewModel) }
    state.checklistDraft.editing?.let { editor -> ChecklistEditorSheet(editor, state, viewModel) }
    if (state.pickingMember) AssigneeSheet(state, viewModel)
    if (state.editingReminder) ReminderSheet(state, viewModel)
    if (state.editingEffort) EffortSheet(state, viewModel)
    if (state.confirmingDelete) DeleteItemSheet(state, viewModel)
    if (state.askNotifications) {
        RequireNotificationPermission(onResult = { viewModel.onNotificationsAnswered() })
    }
}

/**
 * The item's colour block: the space it is in, the way back, its name typed in place with the pencil that says so, and
 * the delete button for who can delete. The rules refuse anyone else, so the button has nothing to say to them.
 */
@Composable
private fun ItemHeader(state: ItemUiState, viewModel: ItemViewModel, onBack: () -> Unit) {
    OrbitColorHeader(
        title = state.shownTitle,
        label = state.spaceName.orEmpty(),
        backDescription = stringResource(Res.string.item_back),
        onBack = onBack,
        trailing = if (state.canDelete) {
            { OrbitIconButton(Res.drawable.ic_delete, stringResource(Res.string.item_delete), viewModel::openDelete) }
        } else {
            null
        },
        onTitleChange = if (state.canEdit) viewModel::onTitleChange else null,
        onTitleDone = viewModel::saveDrafts,
        titleDescription = stringResource(Res.string.item_name),
        titlePlaceholder = stringResource(Res.string.item_name_placeholder),
        focusTitle = state.isNew,
    )
}

/** Create on a new item; Mark done, or quietly Reopen, on a written one without entries. */
private fun primaryAction(state: ItemUiState, viewModel: ItemViewModel): (@Composable () -> Unit)? = when {
    state.isNew -> {
        {
            OrbitButton(
                stringResource(if (state.proposing) Res.string.plan_done else Res.string.item_create),
                viewModel::create,
                Modifier.fillMaxWidth(),
                state.canCreate
            )
        }
    }

    state.showsDone && state.isDone -> {
        {
            OrbitTonalButton(
                stringResource(Res.string.item_reopen),
                viewModel::reopen,
                Modifier.fillMaxWidth(),
                state.canDo
            )
        }
    }

    state.showsDone -> {
        {
            OrbitButton(
                stringResource(Res.string.item_complete),
                viewModel::complete,
                Modifier.fillMaxWidth(),
                state.canComplete
            )
        }
    }

    else -> null
}

private fun LazyListScope.itemBody(
    state: ItemUiState,
    viewModel: ItemViewModel,
    spaceId: String,
    itemId: String,
    onOpenCost: (String) -> Unit,
    onAddExpense: () -> Unit,
) {
    when {
        state.loading -> item {
            OrbitLoadingState(stringResource(Res.string.item_loading), Modifier.fillMaxWidth())
        }

        state.loadFailed -> item {
            OrbitErrorState(
                title = stringResource(Res.string.item_load_failed),
                body = stringResource(Res.string.item_load_failed_body),
                retryText = stringResource(Res.string.retry),
                onRetry = viewModel::retry,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        state.notFound -> item {
            OrbitEmptyState(
                title = stringResource(Res.string.item_not_found),
                body = stringResource(Res.string.item_not_found_body),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        else -> {
            if (state.failed) {
                item(key = "failed") { OrbitErrorText(stringResource(Res.string.item_action_failed)) }
            }
            if (state.costInvalid) {
                item(key = "cost-invalid") { OrbitErrorText(stringResource(Res.string.cost_invalid)) }
            }
            if (state.showsReply) {
                item(key = "reply") { ItemReplyCard(state, viewModel, orbitItem(Modifier.fillMaxWidth())) }
            }
            val rows = ItemRow.entries.filter {
                (it != ItemRow.REMINDER || state.showsReminder) && (it != ItemRow.COST || state.costShown)
            }
            orbitGroup(rows, key = { it.name }) { row -> ItemActionRow(row, state, viewModel, onOpenCost) }
            state.planningWarnings.forEachIndexed { index, warning ->
                item(key = "planning-warning-$index") {
                    OrbitWarningText(warning.label(state.memberNames), orbitItem(Modifier.fillMaxWidth()))
                }
            }
            if (state.costShown && state.cost != null && itemId.isNotEmpty()) {
                item(key = "cost-tip") {
                    ContextualTipCard(ContextualTip.ITEM_COST, orbitItem(Modifier.fillMaxWidth()))
                }
            }
            gap("description")
            item(key = "description") {
                OrbitDetailsField(
                    value = state.shownDescription,
                    onValueChange = viewModel::onDescriptionChange,
                    placeholder = stringResource(Res.string.item_description),
                    onDone = viewModel::saveDrafts,
                    modifier = orbitItem(Modifier.fillMaxWidth()),
                    enabled = state.canEdit,
                )
            }
            checklist(state, viewModel)
            if (state.canAddExpense) {
                gap("add-expense")
                item(key = "add-expense") {
                    OrbitTonalButton(
                        text = stringResource(Res.string.checklist_add_expense),
                        onClick = onAddExpense,
                        modifier = orbitItem(Modifier.fillMaxWidth()),
                    )
                }
            }
            if (itemId.isNotEmpty()) {
                item(key = "history") { ItemHistory(spaceId, itemId, orbitItem(Modifier.fillMaxWidth())) }
            }
        }
    }
}

/** Who has the item, and who declined it while it has no one by name (ADR 0026). */
@Composable
private fun whoSupporting(state: ItemUiState): String {
    val who = when {
        state.isAnyones -> stringResource(Res.string.module_assignment_anyone)
        state.rotation != null -> stringResource(
            Res.string.item_who_rotation,
            state.assigneeFaces.joinToString { it.name },
        )

        state.assigneeFaces.isEmpty() -> stringResource(Res.string.item_who_empty)
        else -> state.assigneeFaces.joinToString { it.name }
    }
    val declined = state.declinedNames
    return if (declined.isEmpty()) who else stringResource(Res.string.item_who_declined, who, declined.joinToString())
}

/** The gap between the sections of the form, which a lazy list does not space by itself. */
private fun LazyListScope.gap(before: String) = item(key = "gap-$before") { Spacer(Modifier.height(OrbitSpacing.md)) }

/** A row names what it holds and shows its value, or what tapping it adds while it has none. */
@Composable
private fun ItemActionRow(row: ItemRow, state: ItemUiState, viewModel: ItemViewModel, onOpenCost: (String) -> Unit) {
    val modifier = Modifier.fillMaxWidth()
    when (row) {
        ItemRow.WHO -> OrbitActionRow(
            title = stringResource(Res.string.item_who),
            supporting = whoSupporting(state),
            icon = Res.drawable.ic_group,
            onClick = if (state.canEdit) viewModel::openMemberPicker else null,
            modifier = modifier,
            trailing = if (state.assigneeFaces.isEmpty()) null else ({ OrbitFaceStack(state.assigneeFaces.map { it.face() }) }),
        )

        ItemRow.WHEN -> OrbitActionRow(
            title = stringResource(Res.string.item_when),
            supporting = state.schedule?.let { itemWhenLabel(it, state.recurrence) }
                ?: stringResource(Res.string.item_add_date),
            icon = Res.drawable.ic_event,
            onClick = if (state.canEdit) viewModel::editSchedule else null,
            modifier = modifier,
            shape = OrbitShape.Sunny,
        )

        ItemRow.REMINDER -> OrbitActionRow(
            title = stringResource(Res.string.item_reminder),
            supporting = itemReminderSummary(state.reminder) ?: stringResource(Res.string.item_add_reminder),
            wrapText = true,
            icon = Res.drawable.ic_notifications,
            onClick = if (state.canEdit) viewModel::openReminder else null,
            modifier = modifier,
            shape = OrbitShape.Clover,
        )

        // Planned on the expense screen (#300). A new item's goes there and back with it, written on Create.
        ItemRow.COST -> OrbitActionRow(
            title = stringResource(Res.string.item_cost),
            supporting = state.cost?.let { formatMoney(it.total, state.currency) }
                ?: stringResource(Res.string.item_add_cost),
            icon = Res.drawable.ic_wallet,
            onClick = if (state.canPlanCost) ({ onOpenCost(state.draftCost) }) else null,
            modifier = modifier,
        )

        ItemRow.EFFORT -> OrbitActionRow(
            title = stringResource(Res.string.effort_title),
            supporting = state.effort?.let { stringResource(Res.string.effort_points, it.points) }
                ?: stringResource(Res.string.effort_add),
            icon = Res.drawable.ic_zap,
            onClick = if (state.canEdit) viewModel::openEffort else null,
            modifier = modifier,
        )
    }
}

/** Always there, under its header: the entries, what is left first, then the row that adds, as the list apps do. */
private fun LazyListScope.checklist(state: ItemUiState, viewModel: ItemViewModel) {
    item(key = "checklist") {
        OrbitSectionHeader(
            title = stringResource(Res.string.item_checklist),
            modifier = orbitItem(Modifier.fillMaxWidth()),
            count = if (state.hasEntries) {
                stringResource(Res.string.space_item_entry_count, state.checkedCount, state.entryCount)
            } else {
                null
            },
        )
    }
    val rows: List<Any> = if (state.does) state.shownEntries + ADD_ENTRY else state.shownEntries
    orbitGroup(rows, key = { (it as? ChecklistEntry)?.id ?: ADD_ENTRY }) { row ->
        if (row is ChecklistEntry) {
            EntryRow(row, viewModel)
        } else {
            OrbitAddRow(
                value = state.checklistDraft.newEntry,
                onValueChange = viewModel::onNewEntryChange,
                placeholder = stringResource(Res.string.list_add_entry),
                onAdd = viewModel::addNewEntry,
                modifier = Modifier.fillMaxWidth(),
                canAdd = state.canAddEntry,
            )
        }
    }
}

@Composable
private fun EntryRow(entry: ChecklistEntry, viewModel: ItemViewModel) {
    OrbitEntryRow(
        text = entry.text,
        quantity = entry.quantity?.let { stringResource(Res.string.module_checklist_quantity, it) },
        checked = entry.checked,
        onCheckedChange = { viewModel.toggleChecklistEntry(entry.id) },
        checkDescription = stringResource(
            if (entry.checked) Res.string.checklist_uncheck_entry else Res.string.checklist_check_entry,
            entry.text,
        ),
        onClick = { viewModel.editChecklistEntry(entry.id) },
        modifier = Modifier.fillMaxWidth(),
    )
}
