package com.orbit.app.feature.spacetemplate.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.orbit.app.core.designsystem.component.OrbitActionRow
import com.orbit.app.core.designsystem.component.OrbitGroup
import com.orbit.app.core.designsystem.component.OrbitHero
import com.orbit.app.core.designsystem.component.OrbitIconButton
import com.orbit.app.core.designsystem.component.OrbitScreen
import com.orbit.app.core.designsystem.component.OrbitTopBar
import com.orbit.app.domain.model.SpaceTemplate
import com.orbit.app.domain.model.TemplateText
import com.orbit.app.feature.spacetemplate.SpaceTemplateViewModel
import com.orbit.app.feature.spacetemplate.about
import com.orbit.app.feature.spacetemplate.icon
import com.orbit.app.feature.spacetemplate.resource
import orbit.shared.generated.resources.Res
import orbit.shared.generated.resources.back
import orbit.shared.generated.resources.ic_arrow_back
import orbit.shared.generated.resources.templates_title
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/**
 * The templates a new space can start from (#105). Choosing one opens its plan on the review board, where nothing is
 * saved until the user confirms it: [onPlanReady] opens it.
 */
@Composable
fun SpaceTemplateScreen(
    onBack: () -> Unit,
    onPlanReady: () -> Unit,
    viewModel: SpaceTemplateViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(state.planReady) { if (state.planReady) onPlanReady() }
    val words = TemplateText.entries.associateWith { stringResource(it.resource()) }
    OrbitScreen(
        topBar = {
            OrbitTopBar(
                title = stringResource(Res.string.templates_title),
                navigationIcon = { OrbitIconButton(Res.drawable.ic_arrow_back, stringResource(Res.string.back), onBack) },
            )
        },
        scrollable = true,
    ) {
        OrbitHero(stringResource(Res.string.templates_title), Modifier.fillMaxWidth())
        OrbitGroup(SpaceTemplate.entries, key = { it.name }, modifier = Modifier.fillMaxWidth()) { template ->
            OrbitActionRow(
                title = words.getValue(template.title),
                supporting = stringResource(template.about()),
                icon = template.icon(),
                onClick = { viewModel.choose(template, words::getValue) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
