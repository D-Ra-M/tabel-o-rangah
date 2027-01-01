package ru.dram.tabel.nativeapp

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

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
            androidx.compose.foundation.layout.Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Выберите Excel (XLSX, XLSM) или JSON.")
                InfoCard("Архив .tabel можно восстановить в настройках")
            }
        },
        back = { if (!busy) close() },
        dismissButton = { FormButton(dismiss, !busy, R.drawable.ic_close) { Text("Отмена") } },
        confirmButton = {
            FormButton(pick, !busy, R.drawable.ic_import) {
                Text(if (busy) "Чтение файла…" else "Выбрать файл")
            }
        }
    )
}

internal fun validArchive(save: Boolean, name: String, validPassword: Boolean) =
    validPassword && (!save || name.isNotBlank())
