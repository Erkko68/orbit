package com.orbit.app.feature.newspace.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.orbit.app.core.currencyLabel
import com.orbit.app.core.designsystem.component.OrbitButton
import com.orbit.app.core.designsystem.component.OrbitCard
import com.orbit.app.core.designsystem.component.OrbitHero
import com.orbit.app.core.designsystem.component.OrbitIconButton
import com.orbit.app.core.designsystem.component.OrbitLabeledDivider
import com.orbit.app.core.designsystem.component.OrbitMark
import com.orbit.app.core.designsystem.component.OrbitMarkSize
import com.orbit.app.core.designsystem.component.OrbitScreen
import com.orbit.app.core.designsystem.component.OrbitSearchSheet
import com.orbit.app.core.designsystem.component.OrbitTextButton
import com.orbit.app.core.designsystem.component.OrbitTextField
import com.orbit.app.core.designsystem.component.OrbitTonalButton
import com.orbit.app.core.designsystem.component.OrbitTopBar
import com.orbit.app.feature.newspace.NewSpaceUiState
import com.orbit.app.feature.newspace.NewSpaceViewModel
import orbit.shared.generated.resources.Res
import orbit.shared.generated.resources.assistant_offline
import orbit.shared.generated.resources.close
import orbit.shared.generated.resources.currency_search
import orbit.shared.generated.resources.ic_close
import orbit.shared.generated.resources.ic_home
import orbit.shared.generated.resources.ic_link
import orbit.shared.generated.resources.or
import orbit.shared.generated.resources.space_currency
import orbit.shared.generated.resources.space_currency_value
import orbit.shared.generated.resources.spaces_create
import orbit.shared.generated.resources.spaces_create_failed
import orbit.shared.generated.resources.spaces_create_name
import orbit.shared.generated.resources.spaces_join
import orbit.shared.generated.resources.spaces_join_code
import orbit.shared.generated.resources.spaces_join_title
import orbit.shared.generated.resources.spaces_new
import orbit.shared.generated.resources.spaces_setup_assistant
import orbit.shared.generated.resources.spaces_create_manually
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/**
 * Start with the assistant, create a space by hand, or join with an invitation code or link.
 * The assistant opens the existing interview, which handles consent; manual writes open [onOpenSpace].
 */
@Composable
fun NewSpaceScreen(
    onClose: () -> Unit,
    onOpenSpace: (String) -> Unit,
    onOpenAssistant: () -> Unit,
    viewModel: NewSpaceViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(state.openSpaceId) {
        state.openSpaceId?.let(onOpenSpace)
    }
    if (state.pickingCurrency) {
        OrbitSearchSheet(
            title = stringResource(Res.string.space_currency),
            closeDescription = stringResource(Res.string.close),
            onDismiss = viewModel::dismissCurrency,
            query = state.currencyQuery,
            onQueryChange = viewModel::onCurrencyQueryChange,
            searchPlaceholder = stringResource(Res.string.currency_search),
            choices = state.currencyChoices,
            selected = state.currency,
            onSelect = viewModel::selectCurrency,
        )
    }
    OrbitScreen(
        topBar = {
            OrbitTopBar(
                title = "",
                navigationIcon = { OrbitIconButton(Res.drawable.ic_close, stringResource(Res.string.close), onClose) },
            )
        },
        scrollable = true,
    ) {
        OrbitMark(size = OrbitMarkSize.Large)
        OrbitHero(stringResource(Res.string.spaces_new), Modifier.fillMaxWidth())
        OrbitButton(
            text = stringResource(Res.string.spaces_setup_assistant),
            onClick = onOpenAssistant,
            modifier = Modifier.fillMaxWidth(),
            enabled = state.canOpenAssistant,
        )
        if (!state.online) {
            Text(
                text = stringResource(Res.string.assistant_offline),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        OrbitLabeledDivider(stringResource(Res.string.or))
        CreateCard(state, viewModel)
        OrbitLabeledDivider(stringResource(Res.string.or))
        JoinCard(state, viewModel)
    }
}

@Composable
private fun CreateCard(state: NewSpaceUiState, viewModel: NewSpaceViewModel) {
    OrbitCard(Modifier.fillMaxWidth()) {
        Text(stringResource(Res.string.spaces_create_manually), style = MaterialTheme.typography.titleMedium)
        OrbitTextField(
            value = state.name,
            onValueChange = viewModel::onNameChange,
            placeholder = stringResource(Res.string.spaces_create_name),
            modifier = Modifier.fillMaxWidth(),
            isError = state.createFailed,
            supportingText = if (state.createFailed) stringResource(Res.string.spaces_create_failed) else null,
            leadingIcon = Res.drawable.ic_home,
        )
        OrbitTextButton(
            text = stringResource(Res.string.space_currency_value, currencyLabel(state.currency)),
            onClick = viewModel::openCurrency,
            modifier = Modifier.fillMaxWidth(),
            enabled = !state.creating,
        )
        OrbitTonalButton(
            text = stringResource(Res.string.spaces_create),
            onClick = viewModel::createSpace,
            modifier = Modifier.fillMaxWidth(),
            enabled = state.canCreate,
        )
    }
}

@Composable
private fun JoinCard(state: NewSpaceUiState, viewModel: NewSpaceViewModel) {
    OrbitCard(Modifier.fillMaxWidth()) {
        Text(stringResource(Res.string.spaces_join_title), style = MaterialTheme.typography.titleMedium)
        OrbitTextField(
            value = state.joinCode,
            onValueChange = viewModel::onJoinCodeChange,
            placeholder = stringResource(Res.string.spaces_join_code),
            modifier = Modifier.fillMaxWidth(),
            isError = state.joinError != null,
            supportingText = state.joinError?.let { stringResource(it.message()) },
            leadingIcon = Res.drawable.ic_link,
        )
        OrbitTonalButton(
            text = stringResource(Res.string.spaces_join),
            onClick = viewModel::joinSpace,
            modifier = Modifier.fillMaxWidth(),
            enabled = state.canJoin,
        )
    }
}
