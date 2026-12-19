@file:Suppress("MagicNumber")

package ru.dram.tabel.nativeapp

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
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp

@Composable
internal fun FormField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    password: Boolean = false
) {
    val colors = MaterialTheme.colorScheme
    OutlinedTextField(
        value, onValueChange, Modifier.fillMaxWidth(),
        singleLine = true,
        placeholder = placeholder,
        trailingIcon = trailingIcon,
        visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = if (password) {
            KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Password)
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
internal fun FormButton(
    onClick: () -> Unit,
    enabled: Boolean = true,
    icon: Int = R.drawable.ic_check,
    content: @Composable RowScope.() -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val cancel = icon == R.drawable.ic_close || icon == R.drawable.ic_back
    val destructive = icon == R.drawable.ic_trash
    Button(
        onClick,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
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
