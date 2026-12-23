package ru.dram.tabel.nativeapp

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier

@Composable
internal fun ArchiveDialog(job: Work, model: CatalogModel, mode: Mode, close: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("Табель") }
    val save = mode == Mode.Save
    val archive = rememberSaveable(saver = ArchiveChoice.saver) { ArchiveChoice() }
    var encrypt by rememberSaveable { mutableStateOf(true) }
    val secure = if (save) encrypt else archive.protectedFile == true
    var password by remember(archive.protectedFile) { mutableStateOf("") }
    val transfer = Transfer(job.context, job.db, model.gate.grants)
    val contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    var selected by rememberSaveable { mutableStateOf<Uri?>(null) }
    val create = rememberLauncherForActivityResult(contract) { uri ->
        if (uri != null && validSecret(secure, password)) {
            job.saveArchive(uri, transfer, secure, password, close)
        } else {
            selected = uri
        }
    }
    SheetPanel(
        onDismissRequest = { if (!job.busy) close() },
        title = { Text(mode.label) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (save) {
                    InfoCard("Таблицы, папки, фотографии, корзина и настройки. Без истории редактирования таблиц.")
                    ArchiveName(name) { name = it }
                    if (selected == null) CheckLine("С паролем", secure) { encrypt = it }
                } else {
                    InfoCard("Для восстановления нужен пустой каталог с пустой корзиной.")
                    archive.Picker(job)
                }
                if (selected != null) InfoCard("Файл выбран. Повторите пароль для сохранения.")
                ArchivePassword(secure, save || archive.protectedFile == false, password) { password = it }
            }
        },
        dismissButton = { FormButton(close, enabled = !job.busy, icon = R.drawable.ic_close) { Text("Отмена") } },
        confirmButton = {
            FormButton(
                {
                    if (save) {
                        val destination = selected
                        if (destination == null) {
                            create.launch(archiveName(name))
                        } else {
                            selected = null
                            job.saveArchive(destination, transfer, secure, password, close)
                        }
                    } else {
                        archive.restore(job, model, transfer, password, close)
                    }
                },
                enabled = archive.ready(job.busy, save, name, validSecret(secure, password))
            ) { Text(if (save) "Сохранить" else "Восстановить") }
        }
    )
}

@Composable
private fun ArchiveName(name: String, update: (String) -> Unit) {
    FormField(
        name,
        { update(it.take(NAME_LIMIT)) },
        placeholder = { Text("Название архива") },
        trailingIcon = { Voice { update(it.take(NAME_LIMIT)) } }
    )
}

@Composable
private fun ArchivePassword(secure: Boolean, warn: Boolean, password: String, update: (String) -> Unit) {
    if (secure) {
        FormField(
            password,
            { update(it.take(PASSWORD_LIMIT)) },
            placeholder = { Text("Пароль от 10 символов") },
            password = true
        )
    } else if (warn) {
        InfoCard("Открытый архив. Любой, у кого есть файл, сможет прочитать все данные.")
    }
}

private const val MIN_SECRET = 10
private const val PASSWORD_LIMIT = 256
private fun validSecret(secure: Boolean, password: String) =
    !secure || password.length >= MIN_SECRET && password.isNotBlank()

private fun Work.saveArchive(uri: Uri, transfer: Transfer, secure: Boolean, password: String, close: () -> Unit) {
    run("Откройте все защищённые папки и таблицы, проверьте свободное место.", {
        require(validSecret(secure, password))
        try {
            stagedArchive(context.cacheDir, { transfer.export(it, if (secure) password else "") }) {
                checkNotNull(context.contentResolver.openOutputStream(uri, "wt"))
            }
        } catch (_: java.io.IOException) {
            throw TransferFailure("Не удалось записать архив. Проверьте место. Не используйте неполную копию.")
        }
    }) {
        toast("Архив сохранён")
        close()
    }
}
