package com.orbit.app.core.designsystem.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization

/**
 * The long text of something, typed where it is read: a panel as tall as its text, which grows as it is typed, with
 * [placeholder] until there is some. Leaving the field calls [onDone].
 */
@Composable
fun OrbitDetailsField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val scheme = MaterialTheme.colorScheme
    val style = MaterialTheme.typography.bodyLarge
    val field = rememberFieldValue(value)
    OrbitCard(modifier) {
        BasicTextField(
            value = field.value,
            onValueChange = {
                field.value = it
                onValueChange(it.text)
            },
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged { if (!it.isFocused) onDone() }
                .semantics { contentDescription = placeholder },
            enabled = enabled,
            textStyle = style.copy(color = scheme.onSurface),
            cursorBrush = SolidColor(scheme.onSurface),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            decorationBox = { inner ->
                Box {
                    if (field.value.text.isEmpty()) {
                        Text(placeholder, style = style, color = scheme.onSurfaceVariant)
                    }
                    inner()
                }
            },
        )
    }
}
