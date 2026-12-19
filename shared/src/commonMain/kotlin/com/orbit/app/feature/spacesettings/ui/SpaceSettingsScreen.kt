package com.orbit.app.feature.spacesettings.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.orbit.app.core.currencyLabel
import com.orbit.app.core.dateLabel
import com.orbit.app.core.designsystem.component.OrbitAction
import com.orbit.app.core.designsystem.component.OrbitActionGroup
import com.orbit.app.core.designsystem.component.OrbitActionRow
import com.orbit.app.core.designsystem.component.OrbitEmptyState
import com.orbit.app.core.designsystem.component.OrbitAvatar
import com.orbit.app.core.designsystem.component.OrbitAvatarSize
import com.orbit.app.core.designsystem.component.OrbitDialog
import com.orbit.app.core.designsystem.component.OrbitErrorText
import com.orbit.app.core.designsystem.component.OrbitGroup
import com.orbit.app.core.designsystem.component.OrbitGroupRow
import com.orbit.app.core.designsystem.component.OrbitIconButton
import com.orbit.app.core.designsystem.component.OrbitScreen
import com.orbit.app.core.designsystem.component.OrbitSearchSheet
import com.orbit.app.core.designsystem.component.OrbitSectionHeader
import com.orbit.app.core.designsystem.component.OrbitSheet
import com.orbit.app.core.designsystem.component.OrbitSwitchRow
import com.orbit.app.core.designsystem.component.OrbitTextField
import com.orbit.app.core.designsystem.component.OrbitTopBar
import com.orbit.app.core.designsystem.component.memberShape
import com.orbit.app.core.designsystem.theme.OrbitShape
import com.orbit.app.core.designsystem.theme.OrbitTheme
import com.orbit.app.core.share.TextSharer
import com.orbit.app.domain.usecase.EffortShare
import com.orbit.app.feature.member.SpaceMember
import com.orbit.app.feature.member.SpaceMembersViewModel
import com.orbit.app.feature.member.fairness.FairnessStatus
import com.orbit.app.feature.member.fairness.FairnessViewModel
import com.orbit.app.feature.member.fairness.fairnessLabel
import com.orbit.app.feature.spacesettings.MemberPermission
import com.orbit.app.feature.spacesettings.SpaceSettingsUiState
import com.orbit.app.feature.spacesettings.SpaceSettingsViewModel
import com.orbit.app.feature.spacesettings.invite.InviteSheet
import com.orbit.app.feature.spacesettings.invite.InviteViewModel
import com.orbit.app.feature.spacesettings.notifications.NotificationsSection
import com.orbit.app.feature.spacesettings.notifications.NotificationsViewModel
import com.orbit.app.feature.tidyup.TidyUpSheet
import orbit.shared.generated.resources.Res
import orbit.shared.generated.resources.account_edit_name
import orbit.shared.generated.resources.activity_settings_body
import orbit.shared.generated.resources.activity_title
import orbit.shared.generated.resources.back
import orbit.shared.generated.resources.cancel
import orbit.shared.generated.resources.close
import orbit.shared.generated.resources.currency_failed
import orbit.shared.generated.resources.currency_no_conversion
import orbit.shared.generated.resources.currency_search
import orbit.shared.generated.resources.delete_space_body
import orbit.shared.generated.resources.delete_space_confirm
import orbit.shared.generated.resources.delete_space_failed
import orbit.shared.generated.resources.delete_space_title
import orbit.shared.generated.resources.fairness_period
import orbit.shared.generated.resources.ic_arrow_back
import orbit.shared.generated.resources.ic_broom
import orbit.shared.generated.resources.ic_clock
import orbit.shared.generated.resources.ic_delete
import orbit.shared.generated.resources.ic_edit
import orbit.shared.generated.resources.ic_group
import orbit.shared.generated.resources.ic_home
import orbit.shared.generated.resources.ic_logout
import orbit.shared.generated.resources.ic_person_add
import orbit.shared.generated.resources.ic_undo
import orbit.shared.generated.resources.ic_wallet
import orbit.shared.generated.resources.invite_title
import orbit.shared.generated.resources.leave_body
import orbit.shared.generated.resources.leave_confirm
import orbit.shared.generated.resources.leave_failed
import orbit.shared.generated.resources.leave_title
import orbit.shared.generated.resources.member_away_until
import orbit.shared.generated.resources.member_you
import orbit.shared.generated.resources.permissions_failed
import orbit.shared.generated.resources.permissions_note
import orbit.shared.generated.resources.permissions_title
import orbit.shared.generated.resources.members_empty_body
import orbit.shared.generated.resources.members_empty_title
import orbit.shared.generated.resources.members_members
import orbit.shared.generated.resources.space_currency
import orbit.shared.generated.resources.space_settings
import orbit.shared.generated.resources.space_archive
import orbit.shared.generated.resources.space_archive_body
import orbit.shared.generated.resources.space_archive_confirm
import orbit.shared.generated.resources.space_archive_failed
import orbit.shared.generated.resources.space_restore
import orbit.shared.generated.resources.space_restore_body
import orbit.shared.generated.resources.space_read_only_body
import orbit.shared.generated.resources.spaces_archived
import orbit.shared.generated.resources.spaces_section
import orbit.shared.generated.resources.space_settings_delete
import orbit.shared.generated.resources.space_settings_delete_body
import orbit.shared.generated.resources.space_settings_failed
import orbit.shared.generated.resources.space_settings_invite_body
import orbit.shared.generated.resources.space_settings_leave
import orbit.shared.generated.resources.space_settings_leave_body
import orbit.shared.generated.resources.space_settings_name
import orbit.shared.generated.resources.space_settings_save
import orbit.shared.generated.resources.tidy_up
import orbit.shared.generated.resources.tidy_up_supporting
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/**
 * The settings of a space, a screen of its own: an owner or admin edits the name and colour, which Save writes, then
 * everyone sees the members, a tap on one opening their screen through [onOpenMember], and the space's activity
 * through [onOpenActivity]. Tidy up proposes what could be deleted (#96). An owner or admin invites people in a sheet. At the bottom the owner deletes the space and anyone else leaves it, after a dialog, and then
 * [onGone] runs.
 */
@Composable
fun SpaceSettingsScreen(
    spaceId: String,
    onBack: () -> Unit,
    onOpenMember: (String) -> Unit,
    onOpenActivity: () -> Unit,
    onGone: () -> Unit,
    viewModel: SpaceSettingsViewModel = koinViewModel { parametersOf(spaceId) },
    membersViewModel: SpaceMembersViewModel = koinViewModel(key = "members-$spaceId") { parametersOf(spaceId) },
    inviteViewModel: InviteViewModel = koinViewModel(key = "invite-$spaceId") { parametersOf(spaceId) },
    sharer: TextSharer = koinInject(),
    fairnessViewModel: FairnessViewModel = koinViewModel(key = "fairness-$spaceId") { parametersOf(spaceId) },
    notificationsViewModel: NotificationsViewModel =
        koinViewModel(key = "notifications-$spaceId") { parametersOf(spaceId) },
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val members by membersViewModel.uiState.collectAsStateWithLifecycle()
    val invite by inviteViewModel.uiState.collectAsStateWithLifecycle()
    val fairness by fairnessViewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(state.gone) {
        if (state.gone) onGone()
    }
    val noOtherMembers = members.hasNoOtherMembers
    OrbitScreen(
        topBar = {
            OrbitTopBar(
                title = stringResource(Res.string.space_settings),
                navigationIcon = { OrbitIconButton(Res.drawable.ic_arrow_back, stringResource(Res.string.back), onBack) },
            )
        },
        scrollable = true,
    ) {
        if (state.readOnly) Text(stringResource(Res.string.space_read_only_body))
        // The space, then its people, then the way out: the same groups as the account (#293).
        OrbitActionGroup(
            listOfNotNull(
                OrbitAction(
                    title = stringResource(Res.string.account_edit_name),
                    supporting = state.spaceName,
                    icon = Res.drawable.ic_edit,
                    shape = OrbitShape.Cookie,
                    onClick = viewModel::openRename,
                ).takeIf { state.canEdit },
                OrbitAction(
                    title = stringResource(Res.string.space_currency),
                    supporting = currencyLabel(state.currency),
                    icon = Res.drawable.ic_wallet,
                    shape = OrbitShape.Cookie,
                    onClick = viewModel::openCurrency,
                ).takeIf { state.canEdit },
                OrbitAction(
                    title = stringResource(Res.string.invite_title),
                    supporting = stringResource(Res.string.space_settings_invite_body),
                    icon = Res.drawable.ic_person_add,
                    shape = OrbitShape.Clover,
                    onClick = inviteViewModel::open,
                ).takeIf { !state.readOnly && invite.canInvite && !noOtherMembers },
                OrbitAction(
                    title = stringResource(Res.string.activity_title),
                    supporting = stringResource(Res.string.activity_settings_body),
                    icon = Res.drawable.ic_clock,
                    shape = OrbitShape.Flower,
                    onClick = onOpenActivity,
                ),
                OrbitAction(
                    title = stringResource(Res.string.tidy_up),
                    supporting = stringResource(Res.string.tidy_up_supporting),
                    icon = Res.drawable.ic_broom,
                    shape = OrbitShape.Cookie,
                    onClick = viewModel::openTidyUp,
                ).takeUnless { state.readOnly },
            ),
            Modifier.fillMaxWidth(),
        )
        if (members.members.isNotEmpty()) {
            OrbitSectionHeader(
                title = stringResource(Res.string.members_members),
                modifier = Modifier.fillMaxWidth(),
                count = members.members.size.toString(),
            )
            OrbitGroup(members.sortedByRole, key = { it.id }, modifier = Modifier.fillMaxWidth()) {
                MemberRow(it, onOpenMember, fairness.share(it.id))
            }
        }
        if (noOtherMembers) {
            OrbitEmptyState(
                stringResource(Res.string.members_empty_title),
                stringResource(Res.string.members_empty_body),
                Modifier.fillMaxWidth(),
            )
            if (invite.canInvite && !state.readOnly) {
                OrbitActionRow(
                    stringResource(Res.string.invite_title), Res.drawable.ic_person_add, inviteViewModel::open,
                    Modifier.fillMaxWidth(), wrapText = true,
                )
            }
        }
        Text(stringResource(Res.string.fairness_period), style = MaterialTheme.typography.bodySmall)
        FairnessStatus(fairness) {
            fairnessViewModel.retry()
            membersViewModel.retry()
        }
        if (state.role != null) {
            MemberPermissions(state, viewModel)
            if (!state.readOnly) NotificationsSection(notificationsViewModel)
            ExitActions(state, viewModel)
        }
    }
    if (state.renaming && !state.readOnly) RenameSheet(state, viewModel)
    if (state.pickingCurrency && !state.readOnly) {
        OrbitSearchSheet(
            title = stringResource(Res.string.space_currency),
            closeDescription = stringResource(Res.string.close),
            onDismiss = viewModel::dismissCurrency,
            query = state.currencyQuery,
            onQueryChange = viewModel::onCurrencyQueryChange,
            searchPlaceholder = stringResource(Res.string.currency_search),
            choices = state.currencyChoices,
            selected = state.currency,
            onSelect = viewModel::changeCurrency,
            enabled = !state.savingCurrency,
            note = stringResource(Res.string.currency_no_conversion),
            error = if (state.currencyFailed) stringResource(Res.string.currency_failed) else null,
        )
    }
    if (state.tidyUpOpen && !state.readOnly) TidyUpSheet(spaceId, onDismiss = viewModel::closeTidyUp)
    if (invite.open && !state.readOnly) InviteSheet(invite, inviteViewModel, sharer)
    if (state.confirmingExit && !state.readOnly) ExitDialog(state, viewModel)
    state.archiveTarget?.let { ArchiveConfirmation(state, it, viewModel) }
}

/** The way out of the space: archive or restore it, and delete or leave it, as the member's role allows. */
@Composable
private fun ExitActions(state: SpaceSettingsUiState, viewModel: SpaceSettingsViewModel) {
    OrbitActionGroup(
        listOfNotNull(
            OrbitAction(
                title = stringResource(
                    if (state.archived == true) Res.string.space_restore else Res.string.space_archive,
                ),
                supporting = stringResource(
                    if (state.archived == true) Res.string.spaces_section else Res.string.spaces_archived,
                ),
                icon = if (state.archived == true) Res.drawable.ic_undo else Res.drawable.ic_group,
                shape = OrbitShape.Cookie,
                onClick = viewModel::openArchiveConfirmation,
            ).takeIf { state.canChangeArchive },
            OrbitAction(
                title = stringResource(
                    if (state.deletes) Res.string.space_settings_delete else Res.string.space_settings_leave,
                ),
                supporting = stringResource(
                    if (state.deletes) Res.string.space_settings_delete_body else Res.string.space_settings_leave_body,
                ),
                icon = if (state.deletes) Res.drawable.ic_delete else Res.drawable.ic_logout,
                shape = OrbitShape.Burst,
                onClick = viewModel::confirmExit,
                danger = true,
            ).takeUnless { state.readOnly },
        ),
        Modifier.fillMaxWidth(),
    )
}

@Composable
private fun ArchiveConfirmation(state: SpaceSettingsUiState, archiving: Boolean, viewModel: SpaceSettingsViewModel) {
    val title = stringResource(if (archiving) Res.string.space_archive else Res.string.space_restore)
    OrbitSheet(
        title = title,
        closeDescription = stringResource(Res.string.close),
        onDismiss = viewModel::dismissArchiveConfirmation,
        confirmText = stringResource(if (archiving) Res.string.space_archive_confirm else Res.string.space_restore),
        onConfirm = viewModel::confirmArchiveChange,
        confirmEnabled = state.canChangeArchive && !state.savingArchive,
        dismissEnabled = !state.savingArchive,
    ) {
        Text(stringResource(if (archiving) Res.string.space_archive_body else Res.string.space_restore_body))
        if (state.archiveFailed) OrbitErrorText(stringResource(Res.string.space_archive_failed))
    }
}

/** What the owner and admins let members do (ADR 0022): they switch it, everyone else reads it. */
@Composable
private fun MemberPermissions(state: SpaceSettingsUiState, viewModel: SpaceSettingsViewModel) {
    OrbitSectionHeader(stringResource(Res.string.permissions_title), Modifier.fillMaxWidth())
    OrbitGroup(MemberPermission.entries, key = { it.name }, modifier = Modifier.fillMaxWidth()) { permission ->
        OrbitSwitchRow(
            title = stringResource(permission.title),
            supporting = stringResource(permission.body),
            checked = permission.isOn(state.permissions),
            onCheckedChange = { viewModel.togglePermission(permission) },
            enabled = state.canChangePermissions,
            modifier = Modifier.fillMaxWidth(),
        )
    }
    Text(stringResource(Res.string.permissions_note), style = MaterialTheme.typography.bodySmall)
    if (state.permissionsFailed) OrbitErrorText(stringResource(Res.string.permissions_failed))
}

/** Renames the space, as the account renames the user. A failure shows under the field. */
@Composable
private fun RenameSheet(state: SpaceSettingsUiState, viewModel: SpaceSettingsViewModel) {
    OrbitSheet(
        title = stringResource(Res.string.account_edit_name),
        closeDescription = stringResource(Res.string.close),
        onDismiss = viewModel::dismissRename,
        confirmText = stringResource(Res.string.space_settings_save),
        onConfirm = viewModel::save,
        confirmEnabled = state.canSave,
    ) {
        OrbitTextField(
            value = state.name,
            onValueChange = viewModel::onNameChange,
            placeholder = stringResource(Res.string.space_settings_name),
            modifier = Modifier.fillMaxWidth(),
            isError = state.failed,
            supportingText = if (state.failed) stringResource(Res.string.space_settings_failed) else null,
            leadingIcon = Res.drawable.ic_home,
        )
    }
}

@Composable
private fun MemberRow(member: SpaceMember, onOpen: (String) -> Unit, share: EffortShare?) {
    OrbitGroupRow(Modifier.fillMaxWidth(), onClick = { onOpen(member.id) }) {
        OrbitAvatar(
            initials = member.initials,
            accent = OrbitTheme.colors.spaceAccent(member.index),
            photoUrl = member.photoUrl,
            shape = memberShape(member.index),
            size = OrbitAvatarSize.Large,
        )
        Column(Modifier.weight(1f)) {
            Text(
                text = if (member.isYou) stringResource(Res.string.member_you) else member.name,
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = member.awayUntil?.let { stringResource(Res.string.member_away_until, dateLabel(it)) }
                    ?: stringResource(member.role),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            share?.let {
                Text(fairnessLabel(it), style = OrbitTheme.data.small)
            }
        }
    }
}

/** Asks before the owner deletes the space, or before anyone else leaves it. */
@Composable
private fun ExitDialog(state: SpaceSettingsUiState, viewModel: SpaceSettingsViewModel) {
    OrbitDialog(
        title = stringResource(if (state.deletes) Res.string.delete_space_title else Res.string.leave_title),
        dismissText = stringResource(Res.string.cancel),
        onDismiss = viewModel::cancelExit,
        confirmText = stringResource(if (state.deletes) Res.string.delete_space_confirm else Res.string.leave_confirm),
        onConfirm = viewModel::exit,
        confirmEnabled = !state.exiting,
    ) {
        Text(
            text = stringResource(if (state.deletes) Res.string.delete_space_body else Res.string.leave_body),
            style = MaterialTheme.typography.bodyLarge,
        )
        if (state.exitFailed) {
            OrbitErrorText(stringResource(if (state.deletes) Res.string.delete_space_failed else Res.string.leave_failed))
        }
    }
}
