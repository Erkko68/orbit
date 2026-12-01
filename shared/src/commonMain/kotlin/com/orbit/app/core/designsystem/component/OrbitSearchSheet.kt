package com.orbit.app.core.designsystem.component

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Picks one of many, found by typing: a search field over the [choices] (key to label), a tap picking one. [note]
 * says what picking does, [error] why the last pick failed.
 */
@Composable
fun OrbitSearchSheet(
    title: String,
    closeDescription: String,
    onDismiss: () -> Unit,
    query: String,
    onQueryChange: (String) -> Unit,
    searchPlaceholder: String,
    choices: List<Pair<String, String>>,
    selected: String?,
    onSelect: (String) -> Unit,
    enabled: Boolean = true,
    note: String? = null,
    error: String? = null,
) {
    OrbitSheet(title = title, closeDescription = closeDescription, onDismiss = onDismiss) {
        note?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        error?.let { OrbitErrorText(it) }
        OrbitTextField(query, onQueryChange, searchPlaceholder, Modifier.fillMaxWidth())
        OrbitGroup(choices, key = { it.first }, modifier = Modifier.fillMaxWidth()) { (key, label) ->
            OrbitGroupRow(Modifier.fillMaxWidth(), onClick = { if (enabled) onSelect(key) }) {
                Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                OrbitCheck(key == selected, { onSelect(key) }, label, enabled = enabled, compact = true)
            }
        }
    }
}
