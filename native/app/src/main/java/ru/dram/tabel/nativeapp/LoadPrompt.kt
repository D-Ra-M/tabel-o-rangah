package ru.dram.tabel.nativeapp

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

internal fun archiveName(raw: String): String {
    val name = raw.trim().replace('/', '_').replace('\\', '_')
    return if (name.endsWith(".tabel", ignoreCase = true)) name else "$name.tabel"
}

@Composable
internal fun LoadPrompt(dismiss: () -> Unit, close: () -> Unit, busy: Boolean, pick: () -> Unit) {
    SheetPanel(
        onDismissRequest = dismiss,
        title = { Text("Загрузить таблицы") },
        text = {
            Column {
                InfoCard("Архив .tabel можно восстановить в настройках")
                Surface(
                    onClick = pick,
                    enabled = !busy,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = MaterialTheme.shapes.large
                ) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Glyph(R.drawable.ic_import)
                        Text(if (busy) "Чтение файла…" else "Выбрать файл")
                        Text("Excel (XLSX, XLSM) или JSON", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        back = { if (!busy) close() },
        dismissButton = { FormButton(dismiss, !busy, R.drawable.ic_close) { Text("Отмена") } },
        confirmButton = { FormButton(pick, !busy, R.drawable.ic_import) { Text("Загрузить") } }
    )
}

internal fun validArchive(save: Boolean, name: String, validPassword: Boolean) =
    validPassword && (!save || name.isNotBlank())
