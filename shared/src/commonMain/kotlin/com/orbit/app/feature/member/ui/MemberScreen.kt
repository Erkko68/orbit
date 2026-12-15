package com.orbit.app.feature.member.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.orbit.app.core.dateLabel
import com.orbit.app.core.designsystem.component.OrbitActionRow
import com.orbit.app.core.designsystem.component.OrbitAvatar
import com.orbit.app.core.designsystem.component.OrbitAvatarSize
import com.orbit.app.core.designsystem.component.OrbitColorHeader
import com.orbit.app.core.designsystem.component.OrbitEmptyState
import com.orbit.app.core.designsystem.component.OrbitErrorState
import com.orbit.app.core.designsystem.component.OrbitErrorText
import com.orbit.app.core.designsystem.component.OrbitIconButton
import com.orbit.app.core.designsystem.component.OrbitLoadingState
import com.orbit.app.core.designsystem.component.OrbitScreen
import com.orbit.app.core.designsystem.component.OrbitSectionHeader
import com.orbit.app.core.designsystem.component.OrbitTopBar
import com.orbit.app.core.designsystem.component.memberShape
import com.orbit.app.core.designsystem.theme.Ink
import com.orbit.app.core.designsystem.theme.OrbitTheme
import com.orbit.app.feature.member.SpaceMember
import com.orbit.app.feature.member.SpaceMembersViewModel
import com.orbit.app.feature.member.activity.MemberActivity
import com.orbit.app.feature.member.away.MemberAway
import com.orbit.app.feature.member.fairness.FairnessStatus
import com.orbit.app.feature.member.fairness.FairnessViewModel
import com.orbit.app.feature.member.fairness.MemberEffort
import orbit.shared.generated.resources.Res
import orbit.shared.generated.resources.back
import orbit.shared.generated.resources.fairness_period
import orbit.shared.generated.resources.ic_arrow_back
import orbit.shared.generated.resources.ic_lock
import orbit.shared.generated.resources.ic_remove
import orbit.shared.generated.resources.load_failed_body
import orbit.shared.generated.resources.member_away_until
import orbit.shared.generated.resources.member_load_failed
import orbit.shared.generated.resources.member_loading
import orbit.shared.generated.resources.member_not_found
import orbit.shared.generated.resources.member_not_found_body
import orbit.shared.generated.resources.member_remove
import orbit.shared.generated.resources.member_role
import orbit.shared.generated.resources.member_role_failed
import orbit.shared.generated.resources.retry
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/**
 * One member of a space, a screen of its own: a header in their colour with their face, name and role, then, for the
 * owner, a Role row that opens the role sheet, and what they have and did lately, an item of which opens through
 * [onOpenItem].
 */
@Composable
fun MemberScreen(
    spaceId: String,
    userId: String,
    onBack: () -> Unit,
    onOpenItem: (String) -> Unit,
    viewModel: SpaceMembersViewModel = koinViewModel(key = "members-$spaceId") { parametersOf(spaceId) },
    fairnessViewModel: FairnessViewModel = koinViewModel(key = "fairness-$spaceId") { parametersOf(spaceId) },
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val fairness by fairnessViewModel.uiState.collectAsStateWithLifecycle()
    val member = state.members.firstOrNull { it.id == userId }
    OrbitScreen(
        topBar = {
            if (member != null) {
                MemberHeader(member, state.spaceName, onBack)
            } else {
                OrbitTopBar(
                    title = state.spaceName,
                    navigationIcon = { OrbitIconButton(Res.drawable.ic_arrow_back, stringResource(Res.string.back), onBack) },
                )
            }
        },
        scrollable = true,
    ) {
        when {
            member != null -> {
                if (member.isYou && !state.archived) MemberAway(spaceId, userId, Modifier.fillMaxWidth())
                if (member.canChangeRole) {
                    OrbitActionRow(
                        title = stringResource(Res.string.member_role),
                        supporting = stringResource(member.role),
                        icon = Res.drawable.ic_lock,
                        onClick = { viewModel.openRoles(member.id) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (member.canRemove) {
                    OrbitActionRow(
                        title = stringResource(Res.string.member_remove, member.name),
                        icon = Res.drawable.ic_remove,
                        onClick = { viewModel.askRemove(member.id) },
                        danger = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (state.roleFailedOnScreen(member.id)) {
                    OrbitErrorText(stringResource(Res.string.member_role_failed))
                }
                MemberActivity(spaceId, userId, onOpenItem)
                OrbitSectionHeader(stringResource(Res.string.fairness_period), Modifier.fillMaxWidth())
                FairnessStatus(fairness, fairnessViewModel::retry)
                fairness.share(userId)?.let { MemberEffort(it) }
            }

            state.loading -> OrbitLoadingState(stringResource(Res.string.member_loading), Modifier.fillMaxWidth())
            state.loadFailed -> OrbitErrorState(
                title = stringResource(Res.string.member_load_failed),
                body = stringResource(Res.string.load_failed_body),
                retryText = stringResource(Res.string.retry),
                onRetry = viewModel::retry,
                modifier = Modifier.fillMaxWidth(),
            )

            else -> OrbitEmptyState(
                title = stringResource(Res.string.member_not_found),
                body = stringResource(Res.string.member_not_found_body),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
    RoleSheet(state, viewModel)
    RemoveMemberDialog(state, viewModel)
    TransferDialog(state, viewModel)
    // A removal the user just made: their screen has nothing left to show. Someone else's shows "not found".
    state.removedMemberId?.let {
        LaunchedEffect(it) {
            onBack()
            viewModel.onRemovalHandled()
        }
    }
}

/** Shows who it is, in their colour: nothing in it is edited. */
@Composable
private fun MemberHeader(member: SpaceMember, spaceName: String, onBack: () -> Unit) {
    OrbitColorHeader(
        title = member.name,
        label = spaceName,
        backDescription = stringResource(Res.string.back),
        onBack = onBack,
        detail = member.awayUntil?.let {
            stringResource(Res.string.member_away_until, dateLabel(it)).uppercase()
        } ?: stringResource(member.role).uppercase(),
        leading = {
            OrbitAvatar(
                initials = member.initials,
                accent = Ink,
                contentColor = OrbitTheme.accent.vivid,
                photoUrl = member.photoUrl,
                shape = memberShape(member.index),
                size = OrbitAvatarSize.Hero,
            )
        },
    )
}
