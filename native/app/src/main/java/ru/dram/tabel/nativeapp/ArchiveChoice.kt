package ru.dram.tabel.nativeapp

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

internal class ArchiveChoice {
    companion object {
        val saver = listSaver<ArchiveChoice, Any>(
            save = { listOf(it.selected?.toString().orEmpty(), it.label, it.protectedFile ?: false) },
            restore = { values ->
                ArchiveChoice().apply {
                    selected = (values[0] as String).takeIf { it.isNotEmpty() }?.let(Uri::parse)
                    label = values[1] as String
                    protectedFile = if (selected == null) null else values[2] as Boolean
                }
            }
        )
    }

    var protectedFile by mutableStateOf<Boolean?>(null)
        private set
    private var selected by mutableStateOf<Uri?>(null)
    private var label by mutableStateOf("Выбрать файл")

    fun ready(busy: Boolean, save: Boolean, name: String, valid: Boolean) =
        !busy && (save || selected != null) && validArchive(save, name, valid)

    @Composable
    fun Picker(job: Work) {
        val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { file ->
            if (file != null) {
                selected = null
                protectedFile = null
                label = "Выбрать файл"
                job.run("Выберите архив приложения с расширением .tabel", {
                    val columns = arrayOf(OpenableColumns.DISPLAY_NAME)
                    val name = job.context.contentResolver.query(file, columns, null, null, null)?.use {
                        if (it.moveToFirst()) it.getString(0) else null
                    } ?: error("Нет имени файла")
                    require(name.endsWith(".tabel", ignoreCase = true))
                    name to checkNotNull(job.context.contentResolver.openInputStream(file)).use(::archiveProtected)
                }) {
                    selected = file
                    label = it.first
                    protectedFile = it.second
                }
            }
        }
        Surface(
            onClick = { picker.launch(arrayOf("*/*")) },
            enabled = !job.busy,
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.padding(vertical = 8.dp)
        ) {
            Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Glyph(R.drawable.ic_import)
                Text(label, maxLines = 2)
                Text("Архив .tabel", style = MaterialTheme.typography.bodySmall)
            }
        }
    }

    fun restore(job: Work, model: CatalogModel, transfer: Transfer, secret: String, close: () -> Unit) {
        val file = selected ?: return
        job.run("Проверьте пароль, архив и отсутствие таблиц и папок, включая корзину.", {
            checkNotNull(job.context.contentResolver.openInputStream(file)).use { transfer.restore(it, secret) }
        }) {
            model.open(null)
            job.toast(
                if (it) {
                    "Данные восстановлены"
                } else {
                    "Данные восстановлены. Перезапустите приложение для повтора настроек."
                }
            )
            close()
        }
    }
}
