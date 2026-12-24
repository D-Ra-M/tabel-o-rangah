@file:Suppress("MagicNumber")

package ru.dram.tabel.nativeapp

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

@Suppress("LongParameterList")
@Composable
internal fun FormField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    password: Boolean = false,
    focus: Boolean = false,
    numeric: Boolean = false
) {
    val colors = MaterialTheme.colorScheme
    val requester = androidx.compose.runtime.remember { androidx.compose.ui.focus.FocusRequester() }
    androidx.compose.runtime.LaunchedEffect(focus) { if (focus) requester.requestFocus() }
    var visible by remember { mutableStateOf(false) }
    OutlinedTextField(
        value, onValueChange, Modifier.fillMaxWidth().focusRequester(requester),
        singleLine = true,
        placeholder = placeholder,
        trailingIcon = if (!password) {
            trailingIcon
        } else {
            {
                androidx.compose.material3.IconButton({ visible = !visible }) {
                    if (visible) {
                        Glyph(R.drawable.ic_eye_off, label = "Скрыть")
                    } else {
                        Glyph(R.drawable.ic_eye, label = "Показать")
                    }
                }
            }
        },
        visualTransformation = if (password && !visible) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = if (password) {
            KeyboardOptions(keyboardType = if (numeric) KeyboardType.NumberPassword else KeyboardType.Password)
        } else {
            KeyboardOptions.Default
        },
        shape = RoundedCornerShape(15.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = colors.surfaceVariant,
            unfocusedContainerColor = colors.surfaceVariant,
            unfocusedBorderColor = Color.Transparent,
            focusedBorderColor = colors.primary
        )
    )
}

@Composable
internal fun FormError(message: String) {
    Text(message, Modifier.fillMaxWidth(), MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
}

@Composable
internal fun FormButton(
    onClick: () -> Unit,
    enabled: Boolean = true,
    icon: Int = R.drawable.ic_check,
    content: @Composable RowScope.() -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val presses = remember { MutableInteractionSource() }
    val cancel = icon == R.drawable.ic_close || icon == R.drawable.ic_back
    val destructive = icon == R.drawable.ic_trash
    Button(
        onClick,
        interactionSource = presses,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).pressFeedback(presses),
        enabled = enabled,
        shape = RoundedCornerShape(24.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(8.dp),
        colors = when {
            cancel -> ButtonDefaults.buttonColors(colors.surfaceVariant, colors.onSurface)
            destructive -> ButtonDefaults.buttonColors(colors.error, colors.onError)
            else -> ButtonDefaults.buttonColors()
        }
    ) {
        Glyph(icon, modifier = Modifier.padding(end = 6.dp).size(20.dp))
        content()
    }
}

@Composable
internal fun InlineAction(
    onClick: () -> Unit,
    enabled: Boolean = true,
    icon: Int,
    content: @Composable RowScope.() -> Unit
) {
    androidx.compose.material3.TextButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.heightIn(min = 48.dp),
        shape = MaterialTheme.shapes.medium
    ) {
        Glyph(icon, modifier = Modifier.padding(end = 6.dp).size(20.dp))
        content()
    }
}
