package ru.dram.tabel.nativeapp

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import ru.dram.tabel.nativeapp.security.AccessModel

@Composable
internal fun Home(
    state: ThemeState,
    choose: (Appearance) -> Unit,
    model: CatalogModel,
    access: AccessModel,
    close: () -> Unit
) {
    val job = work()
    var scoring by rememberSaveable { mutableStateOf(false) }
    var mode by rememberSaveable { mutableStateOf<Mode?>(null) }
    Screen {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            PressIcon(onClick = close) { Glyph(R.drawable.ic_back, label = "Назад") }
            Heading("Настройки")
        }
        Panel {
            MenuLine(R.drawable.ic_edit, "Изменить баллы", !model.busy) { scoring = true }
            MenuLine(R.drawable.ic_backup, Mode.Save.label) { mode = Mode.Save }
            MenuLine(R.drawable.ic_restore, Mode.Restore.label) { mode = Mode.Restore }
        }
        Panel {
            MenuLine(R.drawable.ic_lock, "Блокировка приложения") { access.manage() }
            InfoCard(if (access.lock.enabled) "Блокировка включена" else "Блокировка выключена")
        }
        ThemePicker(state, choose)
    }
    if (scoring) {
        PointDialog(null, { scoring = false }, { scoring = false }) {
            scoring = false
            model.open(model.directory.folder?.id, model.directory.bin)
        }
    }
    mode?.let { ArchiveDialog(job, model, it) { mode = null } }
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
