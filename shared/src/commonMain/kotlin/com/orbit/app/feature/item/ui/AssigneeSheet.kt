package com.orbit.app.feature.item.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.orbit.app.core.designsystem.component.OrbitAvatar
import com.orbit.app.core.designsystem.component.OrbitAvatarSize
import com.orbit.app.core.designsystem.component.OrbitChoiceRow
import com.orbit.app.core.designsystem.component.OrbitCheck
import com.orbit.app.core.designsystem.component.OrbitErrorText
import com.orbit.app.core.designsystem.component.OrbitFace
import com.orbit.app.core.designsystem.component.OrbitGroup
import com.orbit.app.core.designsystem.component.OrbitMemberRow
import com.orbit.app.core.designsystem.component.OrbitGroupRow
import com.orbit.app.core.designsystem.component.OrbitLabeledDivider
import com.orbit.app.core.designsystem.component.OrbitIconButton
import com.orbit.app.core.designsystem.component.OrbitSectionHeader
import com.orbit.app.core.designsystem.component.OrbitSheet
import com.orbit.app.core.designsystem.component.OrbitSwitchRow
import com.orbit.app.core.designsystem.component.OrbitWarningText
import com.orbit.app.core.designsystem.component.memberShape
import com.orbit.app.core.designsystem.theme.OrbitTheme
import com.orbit.app.core.initialsOf
import com.orbit.app.feature.item.ItemFace
import com.orbit.app.feature.item.ItemUiState
import com.orbit.app.feature.item.ItemViewModel
import orbit.shared.generated.resources.Res
import orbit.shared.generated.resources.assignment_move_down
import orbit.shared.generated.resources.assignment_move_up
import orbit.shared.generated.resources.assignment_pick_member
import orbit.shared.generated.resources.assignment_rotation
import orbit.shared.generated.resources.assignment_rotation_add
import orbit.shared.generated.resources.assignment_rotation_fair
import orbit.shared.generated.resources.assignment_rotation_fair_hint
import orbit.shared.generated.resources.assignment_rotation_hint
import orbit.shared.generated.resources.schedule_save
import orbit.shared.generated.resources.close
import orbit.shared.generated.resources.ic_expand_less
import orbit.shared.generated.resources.ic_expand_more
import orbit.shared.generated.resources.item_action_failed
import orbit.shared.generated.resources.module_assignment_anyone
import orbit.shared.generated.resources.or
import org.jetbrains.compose.resources.stringResource

/** A member as a face, in their colour and shape. */
@Composable
internal fun ItemFace.face() = OrbitFace(
    id = id,
    name = name,
    initials = initialsOf(name),
    color = OrbitTheme.colors.spaceAccent(index),
    shape = memberShape(index),
    photoUrl = photoUrl,
)

/**
 * Who has the item: every member is a row, and ticking one gives it to them or takes it off them. Under a divider,
 * Anyone: it belongs to nobody in particular, and ticking a member leaves it.
 */
@Composable
internal fun AssigneeSheet(state: ItemUiState, viewModel: ItemViewModel) {
    OrbitSheet(
        title = stringResource(Res.string.assignment_pick_member),
        closeDescription = stringResource(Res.string.close),
        dismissEnabled = !state.submitting,
        onDismiss = viewModel::dismissMemberPicker,
        confirmText = stringResource(Res.string.schedule_save),
        onConfirm = viewModel::saveAssignment,
        confirmEnabled = state.canSaveAssignment,
    ) {
        if (state.pickingRotation != null) RotationRows(state, viewModel) else MemberRows(state, viewModel)
        // Without planning for everyone, the user gives the item only to themselves (ADR 0022).
        if (state.assignsOthers) AssignOthers(state, viewModel)
        state.editorPlanningWarnings.forEach { OrbitWarningText(it.label(state.memberNames)) }
        if (state.failed) {
            OrbitErrorText(stringResource(Res.string.item_action_failed))
        }
    }
}

/** Under a divider, the ways to give it to more than one member: anyone's, or taking turns. */
@Composable
private fun AssignOthers(state: ItemUiState, viewModel: ItemViewModel) {
    OrbitLabeledDivider(stringResource(Res.string.or))
    OrbitGroup(listOf(false, true), key = { it }, modifier = Modifier.fillMaxWidth()) { rotating ->
        OrbitChoiceRow(
            title = stringResource(if (rotating) Res.string.assignment_rotation else Res.string.module_assignment_anyone),
            checked = if (rotating) state.pickingRotation != null else state.pickingAnyone,
            onClick = if (rotating) viewModel::toggleRotation else viewModel::toggleAnyone,
            enabled = if (rotating) state.canToggleRotation else state.canSubmit,
        )
    }
}

/** Every member is a row, and ticking one gives the item to them or takes it off them. */
@Composable
private fun MemberRows(state: ItemUiState, viewModel: ItemViewModel) {
    OrbitGroup(state.pickableFaces, key = { it.id }, modifier = Modifier.fillMaxWidth()) { member ->
        OrbitMemberRow(
            member.face(),
            member.id in state.pickingAssigneeIds,
            { viewModel.toggleAssignee(member.id) },
            Modifier.fillMaxWidth(),
        )
    }
}

/**
 * The order of the turns: tapping a member gives them the turn (ticked), and the arrows move them earlier or later.
 * The members the order does not have yet follow, and tapping one adds it at the end.
 */
@Composable
private fun RotationRows(state: ItemUiState, viewModel: ItemViewModel) {
    val rotation = state.pickingRotation ?: return
    val turn = rotation.current
    val last = state.pickingRotationFaces.lastIndex
    Text(
        text = stringResource(Res.string.assignment_rotation_hint),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    OrbitGroup(state.pickingRotationFaces, key = { it.id }, modifier = Modifier.fillMaxWidth()) { member ->
        val index = state.pickingRotationFaces.indexOfFirst { it.id == member.id }
        OrbitGroupRow(Modifier.fillMaxWidth(), onClick = { viewModel.giveTurn(member.id) }) {
            val face = member.face()
            OrbitAvatar(
                face.initials,
                face.color,
                photoUrl = face.photoUrl,
                shape = face.shape,
                size = OrbitAvatarSize.Medium
            )
            Text(member.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            if (index > 0) {
                OrbitIconButton(
                    Res.drawable.ic_expand_less,
                    stringResource(Res.string.assignment_move_up, member.name),
                    { viewModel.moveInRotation(member.id, later = false) },
                )
            }
            if (index < last) {
                OrbitIconButton(
                    Res.drawable.ic_expand_more,
                    stringResource(Res.string.assignment_move_down, member.name),
                    { viewModel.moveInRotation(member.id, later = true) },
                )
            }
            OrbitCheck(member.id == turn, { viewModel.giveTurn(member.id) }, member.name, compact = true)
        }
    }
    OrbitGroup(listOf(state.pickingFairRotation), key = { Unit }, modifier = Modifier.fillMaxWidth()) { fair ->
        OrbitSwitchRow(
            title = stringResource(Res.string.assignment_rotation_fair),
            checked = fair,
            onCheckedChange = viewModel::setFairRotation,
            supporting = stringResource(Res.string.assignment_rotation_fair_hint),
            enabled = state.canSetFairRotation,
        )
    }
    if (state.pickingOutsideRotationFaces.isNotEmpty()) {
        OrbitSectionHeader(stringResource(Res.string.assignment_rotation_add), Modifier.fillMaxWidth())
        OrbitGroup(state.pickingOutsideRotationFaces, key = { it.id }, modifier = Modifier.fillMaxWidth()) { member ->
            OrbitGroupRow(Modifier.fillMaxWidth(), onClick = { viewModel.toggleAssignee(member.id) }) {
                val face = member.face()
                OrbitAvatar(
                    face.initials,
                    face.color,
                    photoUrl = face.photoUrl,
                    shape = face.shape,
                    size = OrbitAvatarSize.Medium
                )
                Text(member.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}
