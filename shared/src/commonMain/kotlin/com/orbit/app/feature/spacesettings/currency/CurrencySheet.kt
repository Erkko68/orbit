package com.orbit.app.feature.spacesettings.currency

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.orbit.app.core.designsystem.component.*
import com.orbit.app.domain.model.SpaceCurrency
import orbit.shared.generated.resources.*
import org.jetbrains.compose.resources.stringResource

/** One selection task shared by creation and settings; its caller owns every edit and persistence action. */
@Composable
internal fun CurrencySheet(
    selected: SpaceCurrency?,
    query: String,
    options: List<CurrencyOption>,
    onQuery: (String) -> Unit,
    onSelect: (SpaceCurrency) -> Unit,
    onDismiss: () -> Unit,
    onSave: (() -> Unit)? = null,
    canSave: Boolean = false,
    saving: Boolean = false,
    failed: Boolean = false,
    precisionFailed: Boolean = false,
) {
    OrbitSheet(
        title = stringResource(Res.string.space_currency),
        closeDescription = stringResource(Res.string.close),
        onDismiss = onDismiss,
        confirmText = onSave?.let { stringResource(Res.string.space_settings_save) },
        onConfirm = { onSave?.invoke() },
        confirmEnabled = canSave,
    ) {
        if (onSave != null) Text(
            stringResource(Res.string.currency_no_conversion),
            style = MaterialTheme.typography.bodyMedium
        )
        if (precisionFailed) OrbitErrorText(stringResource(Res.string.currency_precision_failed))
        if (failed) OrbitErrorText(stringResource(Res.string.currency_save_failed))
        OrbitTextField(
            value = query, onValueChange = { if (!saving) onQuery(it) },
            placeholder = stringResource(Res.string.currency_search), modifier = Modifier.fillMaxWidth()
        )
        if (options.isEmpty()) Text(
            stringResource(Res.string.currency_no_results),
            style = MaterialTheme.typography.bodyMedium
        )
        OrbitGroup(options, key = { it.currency.code }, modifier = Modifier.fillMaxWidth()) { option ->
            val currency = option.currency
            val label = option.label
            OrbitGroupRow(Modifier.fillMaxWidth(), onClick = { if (!saving) onSelect(currency) }) {
                Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                OrbitCheck(selected == currency, { if (!saving) onSelect(currency) }, label, compact = true)
            }
        }
    }
}
