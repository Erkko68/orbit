package com.orbit.app.feature.assistant.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.orbit.app.core.dateLabel
import com.orbit.app.core.designsystem.component.OrbitActionRow
import com.orbit.app.core.designsystem.component.OrbitButton
import com.orbit.app.core.designsystem.component.OrbitChatBubble
import com.orbit.app.core.designsystem.component.OrbitChatComposer
import com.orbit.app.core.designsystem.component.OrbitErrorText
import com.orbit.app.core.designsystem.component.OrbitExpandableRow
import com.orbit.app.core.designsystem.component.OrbitFilterChip
import com.orbit.app.core.designsystem.component.OrbitGroup
import com.orbit.app.core.designsystem.component.OrbitHeading
import com.orbit.app.core.designsystem.component.OrbitScreen
import com.orbit.app.core.designsystem.component.OrbitSectionHeader
import com.orbit.app.core.designsystem.component.OrbitShapeBadge
import com.orbit.app.core.designsystem.component.OrbitTextButton
import com.orbit.app.core.designsystem.component.OrbitTonalButton
import com.orbit.app.core.designsystem.component.OrbitWarningText
import com.orbit.app.core.designsystem.theme.Ink
import com.orbit.app.core.designsystem.theme.OrbitShape
import com.orbit.app.core.designsystem.theme.OrbitSpacing
import com.orbit.app.core.designsystem.theme.OrbitTheme
import com.orbit.app.core.today
import com.orbit.app.domain.model.AssistantError
import com.orbit.app.domain.model.InterviewQuestion
import com.orbit.app.domain.model.ProposalChange
import com.orbit.app.feature.assistant.AssistantUiState
import com.orbit.app.feature.assistant.AssistantViewModel
import com.orbit.app.feature.assistant.ChatMessage
import com.orbit.app.feature.assistant.dictation.DictationButton
import com.orbit.app.feature.assistant.message
import com.orbit.app.feature.assistant.removal.RemovalSheet
import com.orbit.app.feature.assistant.title
import com.orbit.app.feature.item.ui.face
import com.orbit.app.feature.item.ui.label
import com.orbit.app.feature.planreview.ProposalRow
import com.orbit.app.feature.spacehome.items.SpaceItemDetails
import com.orbit.app.feature.spacehome.items.spaceItemLabel
import orbit.shared.generated.resources.Res
import orbit.shared.generated.resources.ai_consent_accept
import orbit.shared.generated.resources.ai_consent_body
import orbit.shared.generated.resources.ai_consent_failed
import orbit.shared.generated.resources.ai_consent_nothing_saved
import orbit.shared.generated.resources.ai_consent_title
import orbit.shared.generated.resources.assistant_body
import orbit.shared.generated.resources.assistant_earlier_plan
import orbit.shared.generated.resources.assistant_leave_out
import orbit.shared.generated.resources.assistant_left_out
import orbit.shared.generated.resources.assistant_nothing
import orbit.shared.generated.resources.assistant_plan
import orbit.shared.generated.resources.assistant_plan_ready
import orbit.shared.generated.resources.assistant_plan_supporting
import orbit.shared.generated.resources.assistant_planning
import orbit.shared.generated.resources.assistant_planning_body
import orbit.shared.generated.resources.assistant_planning_title
import orbit.shared.generated.resources.assistant_save
import orbit.shared.generated.resources.assistant_saved
import orbit.shared.generated.resources.assistant_see_tasks
import orbit.shared.generated.resources.assistant_stop
import orbit.shared.generated.resources.assistant_title
import orbit.shared.generated.resources.assistant_write
import orbit.shared.generated.resources.assistant_write_plan
import orbit.shared.generated.resources.assistant_write_task
import orbit.shared.generated.resources.back
import orbit.shared.generated.resources.ic_event
import orbit.shared.generated.resources.ic_sparkle
import orbit.shared.generated.resources.interview_back
import orbit.shared.generated.resources.interview_decide
import orbit.shared.generated.resources.interview_decided
import orbit.shared.generated.resources.interview_error_quota_until
import orbit.shared.generated.resources.interview_loading
import orbit.shared.generated.resources.interview_send
import orbit.shared.generated.resources.interview_skip
import orbit.shared.generated.resources.interview_skipped
import orbit.shared.generated.resources.plan_change_added
import orbit.shared.generated.resources.plan_change_changed
import orbit.shared.generated.resources.plan_save_failed
import orbit.shared.generated.resources.removal_body
import orbit.shared.generated.resources.removal_close
import orbit.shared.generated.resources.removal_none_body
import orbit.shared.generated.resources.removal_title
import orbit.shared.generated.resources.retry
import orbit.shared.generated.resources.sanity_failed
import orbit.shared.generated.resources.space_tab_assistant
import orbit.shared.generated.resources.undo
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/**
 * The assistant, as one conversation about [spaceId], or a new space when it is empty. It opens on what it can do:
 * the composer takes a line to add, and in a space planning is a row. Then messages follow each
 * other, newest at the bottom. A question carries its chips under it, and a plan is a message: its rows can be left
 * out, writing on changes it, and only its button saves it. [onOpenSaved] shows what was saved in a space, at once for
 * a new one. Until the user accepts what it sends (#71), which turns it on (#112), the page is that notice and its
 * button, with nothing to write in. [unavailable] says why the assistant cannot be used, or is null when it can. While
 * a chat is going, the send button stops it.
 */
@Composable
fun AssistantScreen(
    spaceId: String,
    topBar: @Composable () -> Unit,
    onOpenSaved: (String) -> Unit,
    unavailable: String? = null,
    viewModel: AssistantViewModel = koinViewModel(key = "assistant-$spaceId") { parametersOf(spaceId) },
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val newSpace = spaceId.isEmpty()
    LaunchedEffect(state.savedSpaceId) { if (newSpace) state.savedSpaceId?.let(onOpenSaved) }
    val asking = state.consentKnown && !state.consented
    OrbitScreen(
        topBar = {
            Column {
                topBar()
                if (state.consented && !newSpace && (state.planning || state.messages.isNotEmpty())) {
                    OrbitSectionHeader(
                        title = stringResource(if (state.planning) Res.string.assistant_planning else Res.string.space_tab_assistant),
                        // The messages scroll under it.
                        modifier = Modifier.fillMaxWidth().background(OrbitTheme.accent.page).padding(horizontal = OrbitSpacing.md),
                    )
                }
            }
        },
        bottomBar = { if (state.consented) Composer(state, viewModel, unavailable, canStop = state.canStop && !newSpace) },
        primaryAction = if (asking) ({ AcceptButton(state, viewModel) }) else null,
        verticalArrangement = Arrangement.spacedBy(OrbitSpacing.md, Alignment.CenterVertically),
        scrollable = true,
        chat = state.consented,
        list = if (!state.consented || state.messages.isEmpty()) null else chat(state, viewModel) { onOpenSaved(spaceId) },
    ) {
        when {
            asking -> Consent(state)
            state.consented -> Welcome(state, viewModel, unavailable, newSpace)
        }
    }
    state.removal?.let { rows ->
        RemovalSheet(
            title = stringResource(Res.string.removal_title),
            body = stringResource(if (rows.isEmpty()) Res.string.removal_none_body else Res.string.removal_body),
            closeDescription = stringResource(Res.string.removal_close),
            rows = rows,
            toDelete = state.toDelete,
            canDelete = state.canDelete,
            deleting = state.deleting,
            failed = state.deleteFailed,
            onToggle = viewModel::toggleRemoval,
            onConfirm = viewModel::confirmRemoval,
            onDismiss = viewModel::dismissRemoval,
        )
    }
}

/** What the assistant sends and where, before it is on: what the user accepts. */
@Composable
private fun Consent(state: AssistantUiState) {
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(OrbitSpacing.sm),
    ) {
        OrbitShapeBadge(OrbitTheme.accent.vivid, OrbitShape.Cookie) {
            Icon(painterResource(Res.drawable.ic_sparkle), contentDescription = null, tint = Ink)
        }
        Text(
            stringResource(Res.string.ai_consent_title),
            style = MaterialTheme.typography.headlineMedium,
            textAlign = TextAlign.Center,
        )
        Text(
            stringResource(Res.string.ai_consent_body),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Text(
            stringResource(Res.string.ai_consent_nothing_saved),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
        )
        if (state.acceptFailed) OrbitErrorText(stringResource(Res.string.ai_consent_failed))
    }
}

@Composable
private fun AcceptButton(state: AssistantUiState, viewModel: AssistantViewModel) {
    OrbitButton(
        stringResource(Res.string.ai_consent_accept),
        viewModel::acceptConsent,
        Modifier.fillMaxWidth(),
        enabled = !state.accepting,
    )
}

/** The composer, which rides on the keyboard while it is open. */
@Composable
private fun Composer(
    state: AssistantUiState,
    viewModel: AssistantViewModel,
    unavailable: String?,
    canStop: Boolean,
) {
    val canType = state.canType && unavailable == null
    OrbitChatComposer(
        value = state.text,
        onValueChange = viewModel::onTextChange,
        placeholder = stringResource(
            when {
                state.messages.isNotEmpty() -> Res.string.assistant_write
                state.planning -> Res.string.assistant_write_plan
                else -> Res.string.assistant_write_task
            },
        ),
        sendDescription = stringResource(Res.string.interview_send),
        onSend = viewModel::send,
        enabled = canType,
        canSend = state.canSend && unavailable == null,
        trailingIcon = if (canType) {
            { DictationButton(onStart = viewModel::onDictationStart, onTranscript = viewModel::onDictation) }
        } else {
            null
        },
        stopDescription = stringResource(Res.string.assistant_stop).takeIf { canStop },
        onStop = viewModel::stop,
    )
}

/** What the assistant does, before anything is said: what to write, and in a space planning. */
@Composable
private fun Welcome(state: AssistantUiState, viewModel: AssistantViewModel, unavailable: String?, newSpace: Boolean) {
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(OrbitSpacing.sm),
    ) {
        OrbitShapeBadge(OrbitTheme.accent.vivid, OrbitShape.Cookie) {
            Icon(painterResource(Res.drawable.ic_sparkle), contentDescription = null, tint = Ink)
        }
        Text(
            stringResource(if (state.planning) Res.string.assistant_planning_title else Res.string.assistant_title),
            style = MaterialTheme.typography.headlineMedium,
            textAlign = TextAlign.Center,
        )
        Text(
            unavailable ?: stringResource(if (state.planning) Res.string.assistant_planning_body else Res.string.assistant_body),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
    if (state.planning || newSpace) return
    OrbitGroup(listOf(Unit), key = { "plan" }, Modifier.fillMaxWidth()) {
        OrbitActionRow(
            title = stringResource(Res.string.assistant_plan),
            icon = Res.drawable.ic_event,
            onClick = viewModel::startPlanning.takeIf { unavailable == null },
            modifier = Modifier.fillMaxWidth(),
            supporting = stringResource(Res.string.assistant_plan_supporting),
        )
    }
}

/** The messages, newest first: the chat grows up from the composer. */
private fun chat(state: AssistantUiState, viewModel: AssistantViewModel, onSeeTasks: () -> Unit): LazyListScope.() -> Unit = {
    val error = state.error
    val question = state.question
    if (state.loading) {
        item(key = "thinking") {
            OrbitChatBubble(mine = false, loading = true) { Text(stringResource(Res.string.interview_loading)) }
        }
    }
    if (error != null) item(key = "error") { ErrorBubble(error, state, viewModel) }
    val messages = state.messages.asReversed()
    items(messages.size, key = { messages.size - it }) { index ->
        val message = messages[index]
        when {
            message.plan == null || message.plan.proposals.isEmpty() -> OrbitChatBubble(mine = message.mine) {
                Text(words(message))
                if (index == 0 && question != null) QuestionControls(question, state, viewModel)
            }

            message === state.plan -> PlanBubble(message, state, viewModel, onSeeTasks)
            else -> OrbitChatBubble(mine = false) {
                val count = message.plan.accepted.size
                Text(
                    pluralStringResource(Res.plurals.assistant_earlier_plan, count, count),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** What a message without a plan to show says. An empty one of the assistant's found nothing to add. */
@Composable
private fun words(message: ChatMessage): String = when {
    message.decided -> stringResource(Res.string.interview_decided, message.text)
    message.text.isNotEmpty() -> message.text
    message.mine -> stringResource(Res.string.interview_skipped)
    else -> stringResource(Res.string.assistant_nothing)
}

/** The newest plan: what it would add, each row opening in place to leave it out, and the one button that saves it. */
@Composable
private fun PlanBubble(message: ChatMessage, state: AssistantUiState, viewModel: AssistantViewModel, onSeeTasks: () -> Unit) {
    val space = state.spaceName.orEmpty()
    OrbitChatBubble(mine = false) {
        Text(message.text.ifEmpty { stringResource(Res.string.assistant_plan_ready) })
        OrbitGroup(state.rows, key = { it.item.id }, modifier = Modifier.fillMaxWidth()) { row ->
            PlanRow(row, state, viewModel, canLeaveOut = !message.saved)
        }
        if (state.leftOut > 0 && !message.saved) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    pluralStringResource(Res.plurals.assistant_left_out, state.leftOut, state.leftOut),
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                )
                OrbitTextButton(stringResource(Res.string.undo), viewModel::restore)
            }
        }
        if (state.checksFailed && !message.saved) OrbitWarningText(stringResource(Res.string.sanity_failed))
        if (state.saveFailed) OrbitErrorText(stringResource(Res.string.plan_save_failed))
        if (message.saved) {
            Text(stringResource(Res.string.assistant_saved, space), style = MaterialTheme.typography.titleMedium)
            OrbitTonalButton(stringResource(Res.string.assistant_see_tasks), onSeeTasks, Modifier.fillMaxWidth())
        } else {
            OrbitButton(
                stringResource(Res.string.assistant_save, space),
                viewModel::save,
                Modifier.fillMaxWidth(),
                enabled = state.canSave,
            )
        }
    }
}

@Composable
private fun PlanRow(row: ProposalRow, state: AssistantUiState, viewModel: AssistantViewModel, canLeaveOut: Boolean) {
    val item = row.item
    val change = when (row.change) {
        ProposalChange.ADDED -> stringResource(Res.string.plan_change_added)
        ProposalChange.CHANGED -> stringResource(Res.string.plan_change_changed)
        null -> null
    }
    OrbitExpandableRow(
        title = item.title,
        expanded = state.openRow == item.id,
        onToggle = { viewModel.toggleRow(item.id) },
        modifier = Modifier.fillMaxWidth(),
        label = listOfNotNull(change, spaceItemLabel(item, state.today)).joinToString(" · ").ifEmpty { null },
        faces = item.faces.map { it.face() },
        warnings = row.warnings.map { it.label(state.memberNames) },
    ) {
        SpaceItemDetails(item)
        if (canLeaveOut) {
            OrbitTonalButton(
                stringResource(Res.string.assistant_leave_out), { viewModel.leaveOut(item.id) }, Modifier.fillMaxWidth(),
                enabled = !state.loading && !state.saving,
            )
        }
    }
}

/** Why the assistant did not answer, with a retry when it can help and Back once something was answered. */
@Composable
private fun ErrorBubble(error: AssistantError, state: AssistantUiState, viewModel: AssistantViewModel) {
    OrbitChatBubble(mine = false) {
        OrbitHeading(
            title = stringResource(error.title()),
            subtitle = state.quotaResetsOn?.let { stringResource(Res.string.interview_error_quota_until, dateLabel(it)) }
                ?: stringResource(error.message()),
            titleColor = MaterialTheme.colorScheme.error,
        )
        if (state.canRetry) {
            OrbitTonalButton(stringResource(Res.string.retry), viewModel::retry, Modifier.fillMaxWidth())
        }
        if (state.canGoBack) {
            OrbitTextButton(stringResource(Res.string.interview_back), viewModel::back)
        }
    }
}

/** The chips of the [waiting] question, then Back, Skip and Decide for me. */
@Composable
private fun QuestionControls(waiting: InterviewQuestion, state: AssistantUiState, viewModel: AssistantViewModel) {
    Column {
        if (waiting.options.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(OrbitSpacing.sm),
                verticalArrangement = Arrangement.spacedBy(OrbitSpacing.sm),
            ) {
                for (option in waiting.options) {
                    OrbitFilterChip(option, option in state.selected, { viewModel.select(option) })
                }
            }
        }
        FlowRow {
            if (state.canGoBack) {
                OrbitTextButton(stringResource(Res.string.interview_back), viewModel::back)
            }
            OrbitTextButton(stringResource(Res.string.interview_skip), viewModel::skip, enabled = state.canAct)
            if (state.canDecide) {
                OrbitTextButton(stringResource(Res.string.interview_decide), viewModel::decide)
            }
        }
    }
}
