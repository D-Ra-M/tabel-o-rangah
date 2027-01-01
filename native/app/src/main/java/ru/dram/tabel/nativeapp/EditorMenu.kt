package ru.dram.tabel.nativeapp

import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable

@Composable
internal fun EditorMenu(session: EditorSession, ui: EditorUi, enabled: Boolean, dismiss: () -> Unit) {
    DropdownMenu(
        true,
        dismiss,
        shape = MaterialTheme.shapes.large,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        DropdownMenuItem(
            leadingIcon = { Glyph(R.drawable.ic_expand) },
            text = { Text(if (ui.full) "Обычный режим" else "На весь экран") },
            onClick = {
                dismiss()
                ui.full = !ui.full
            }
        )
        DropdownMenuItem(
            leadingIcon = { Glyph(R.drawable.ic_edit) },
            text = { Text("Изменить баллы") },
            enabled = enabled,
            onClick = {
                dismiss()
                ui.scoring = true
            }
        )
        DropdownMenuItem(
            leadingIcon = { Glyph(R.drawable.ic_trash) },
            text = { Text("Удалить строки") },
            enabled = enabled && session.rows.isNotEmpty(),
            onClick = {
                dismiss()
                ui.selecting = true
            }
        )
        DropdownMenuItem(
            leadingIcon = { Glyph(R.drawable.ic_clear) },
            colors = androidx.compose.material3.MenuDefaults.itemColors(
                textColor = MaterialTheme.colorScheme.error,
                leadingIconColor = MaterialTheme.colorScheme.error
            ),
            text = { Text("Очистить таблицу") },
            enabled = enabled && session.rows.isNotEmpty(),
            onClick = {
                dismiss()
                ui.delete(session.rows.map { it.id }.toSet(), clear = true)
            }
        )
    }
}
