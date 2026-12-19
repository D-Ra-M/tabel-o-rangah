package ru.dram.tabel.nativeapp

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import ru.dram.tabel.nativeapp.security.AccessModel

@Composable
internal fun Home(state: ThemeState, choose: (Appearance) -> Unit, access: AccessModel, close: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Screen {
        androidx.compose.material3.TextButton(onClick = close) { Text("На главную") }
        Text(
            stringResource(R.string.title),
            Modifier.padding(top = 12.dp),
            style = MaterialTheme.typography.headlineMedium,
        )
        Text(stringResource(R.string.version), color = colors.onSurfaceVariant)
        Panel {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(
                    painterResource(R.drawable.app_mark),
                    contentDescription = null,
                    modifier = Modifier.size(56.dp).background(colors.primaryContainer, MaterialTheme.shapes.medium),
                )
                Column(Modifier.padding(start = 12.dp)) {
                    Text(stringResource(R.string.empty), style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (access.lock.enabled) "Под паролем" else "На устройстве",
                        color = colors.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            Action(access::open, Icons.Default.PlayArrow, enabled = !access.busy) {
                Text(stringResource(if (access.busy) R.string.loading else R.string.try_rating))
            }
            Action(access::manage, Icons.Default.Lock, enabled = !access.busy, secondary = true) {
                Text(if (access.lock.enabled) "Снять пароль папки" else "Защитить папку")
            }
        }
        ThemePicker(state, choose)
    }
}

@Composable
private fun ThemePicker(state: ThemeState, choose: (Appearance) -> Unit) {
    Panel {
        Column(Modifier.selectableGroup()) {
            Text(
                stringResource(R.string.appearance),
                Modifier.padding(12.dp),
                style = MaterialTheme.typography.titleMedium,
            )
            Appearance.entries.forEach { option ->
                val selected = state.appearance == option
                val colors = MaterialTheme.colorScheme
                Row(
                    Modifier.fillMaxWidth()
                        .background(
                            if (selected) colors.primaryContainer else colors.surface,
                            MaterialTheme.shapes.medium
                        )
                        .selectable(selected, role = Role.RadioButton) { choose(option) }
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected, onClick = null, modifier = Modifier.size(24.dp))
                    Text(stringResource(option.label()), Modifier.padding(start = 16.dp))
                }
            }
            if (state.failed) Text(stringResource(R.string.failure), color = MaterialTheme.colorScheme.error)
        }
    }
}

private fun Appearance.label() = when (this) {
    Appearance.System -> R.string.system
    Appearance.Light -> R.string.light
    Appearance.Dark -> R.string.dark
}
