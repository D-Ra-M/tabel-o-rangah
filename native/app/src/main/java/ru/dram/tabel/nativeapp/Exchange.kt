package ru.dram.tabel.nativeapp

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Checkbox
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.room.withTransaction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.dram.tabel.nativeapp.storage.SavedRow
import ru.dram.tabel.nativeapp.storage.Sheet
import ru.dram.tabel.nativeapp.storage.Stamp
import ru.dram.tabel.nativeapp.storage.TabelDatabase
import ru.dram.tabel.nativeapp.storage.prune
import java.text.SimpleDateFormat
import java.util.Locale

private enum class Mode(val label: String) {
    Load("Загрузить"), Share("Поделиться"), Save("Сохранить архив"), Restore("Перенести из архива")
}

private class Work(val context: Context, val scope: CoroutineScope, val toast: (String) -> Unit) {
    val db = TabelDatabase.get(context)
    var busy by mutableStateOf(false)
    fun <T> run(error: String, task: suspend () -> T, done: (T) -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                done(withContext(Dispatchers.IO) { task() })
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                toast(error)
            } finally {
                busy = false
            }
        }
    }
}

@Composable
private fun work(): Work {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val notify = LocalNotice.current
    return remember(context, notify) { Work(context, scope, notify) }
}

@Composable
internal fun Exchange(model: CatalogModel, ui: Browser) {
    val job = work()
    var menu by remember { mutableStateOf(false) }
    var mode by remember { mutableStateOf<Mode?>(null) }
    var groups by remember { mutableStateOf(emptyList<Group>()) }
    val close = {
        mode = null
        groups = emptyList()
    }
    fun load(uri: Uri) {
        job.run("Проверьте файл JSON, XLSX или XLSM размером до 6 МиБ", { job.context.groups(uri) }) {
            groups = it
            mode = Mode.Load
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(::load) }
    LaunchedEffect(Unit) {
        val intent = (job.context as? Activity)?.intent
        if (intent?.action == Intent.ACTION_VIEW) {
            val source = intent.data
            intent.data = null
            if (source?.scheme == "content") load(source)
        }
    }
    IconButton({ menu = true }, enabled = !job.busy) { Glyph(R.drawable.ic_more, "Действия") }
    if (menu) {
        ExchangeMenu(model, ui, { menu = false }) {
            if (it == Mode.Load) picker.launch(arrayOf("*/*")) else mode = it
        }
    }
    when (mode) {
        Mode.Load, Mode.Share -> Selection(job, model, groups, close)
        Mode.Save, Mode.Restore -> ArchiveDialog(job, model, checkNotNull(mode), close)
        null -> Unit
    }
}

@Composable
private fun Selection(job: Work, model: CatalogModel, groups: List<Group>, close: () -> Unit) {
    val share = groups.isEmpty()
    val page = model.directory
    val names = if (share) page.cards.map { it.sheet.name } else groups.map { it.title }
    var picked by remember { mutableStateOf(if (share) emptySet() else names.indices.toSet()) }
    var photos by remember { mutableStateOf(false) }
    val label = if (share) "Поделиться" else "Загрузить"
    fun submit() {
        if (share) {
            val sheets = picked.sorted().map { page.cards[it].sheet }
            job.run("Не удалось подготовить файлы", { job.context.sendTables(job.db, sheets, photos) }) {
                job.context.startActivity(Intent.createChooser(it, label))
                close()
            }
        } else {
            job.run("Не удалось загрузить таблицы. Проверьте фотографии и свободное место.", {
                Importer(job.context, job.db).load(picked.sorted().map { groups[it] }, page.folder?.id)
            }) {
                model.open(page.folder?.id)
                close()
            }
        }
    }
    SheetPanel(
        onDismissRequest = { if (!job.busy) close() },
        title = { Text("Выбрано " + picked.size) },
        text = {
            Column {
                Row {
                    InlineAction(
                        icon = R.drawable.ic_check,
                        onClick = { picked = names.indices.toSet() }
                    ) { Text("Все") }
                    InlineAction(close, icon = R.drawable.ic_close, enabled = !job.busy) { Text("Отмена") }
                }
                if (share) CheckLine("С фотографиями", photos) { photos = it }
                LazyColumn {
                    items(names.size) { i ->
                        CheckLine(names[i], i in picked) { picked = if (it) picked + i else picked - i }
                    }
                }
            }
        },
        confirmButton = {
            Action(::submit, Icons.AutoMirrored.Filled.Send, picked.isNotEmpty() && !job.busy) { Text(label) }
        }
    )
}

@Composable
private fun CheckLine(label: String, value: Boolean, change: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().heightIn(min = 50.dp).clip(MaterialTheme.shapes.medium)
            .toggleable(value, role = androidx.compose.ui.semantics.Role.Checkbox, onValueChange = change)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(value, null)
        Text(label, Modifier.padding(12.dp), color = colors.onSurface, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun ArchiveDialog(job: Work, model: CatalogModel, mode: Mode, close: () -> Unit) {
    val save = mode == Mode.Save
    var secure by remember { mutableStateOf(true) }
    var password by remember { mutableStateOf("") }
    val transfer = Transfer(job.context, job.db, model.gate.grants)
    val secret = if (secure) password else ""
    val contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    val create = rememberLauncherForActivityResult(contract) { uri ->
        if (uri != null) job.saveArchive(uri, transfer, secure, password, close)
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            job.run("Проверьте пароль, архив и отсутствие таблиц и папок, включая корзину.", {
                checkNotNull(job.context.contentResolver.openInputStream(uri)).use { transfer.restore(it, secret) }
            }) {
                model.open(null)
                job.toast(if (it) "Данные перенесены" else "Данные перенесены, настройки сохранены частично")
                close()
            }
        }
    }
    SheetPanel(
        onDismissRequest = { if (!job.busy) close() },
        title = { Text(mode.label) },
        text = {
            Column(androidx.compose.ui.Modifier.verticalScroll(rememberScrollState())) {
                Text("Таблицы, папки, фотографии, корзина и настройки. Без истории и учебного примера.")
                if (!save) Text("Для переноса нужен пустой каталог с пустой корзиной.")
                CheckLine("С паролем", secure) { secure = it }
                if (secure) {
                    FormField(
                        password,
                        { password = it.take(PASSWORD_LIMIT) },
                        placeholder = { Text("Пароль от 10 символов") },
                        password = true
                    )
                } else {
                    Text("Открытый архив. Любой, у кого есть файл, сможет прочитать все данные.")
                }
            }
        },
        dismissButton = { FormButton(close, enabled = !job.busy, icon = R.drawable.ic_close) { Text("Отмена") } },
        confirmButton = {
            FormButton(
                { if (save) create.launch("Табель.tabel") else open.launch(arrayOf("*/*")) },
                enabled = !job.busy && (validSecret(secure, password))
            ) { Text(if (save) "Сохранить" else "Выбрать архив") }
        }
    )
}

private const val MIN_SECRET = 10
private const val PASSWORD_LIMIT = 256
private fun validSecret(secure: Boolean, password: String) =
    !secure || password.length >= MIN_SECRET && password.isNotBlank()

private const val PAGE_SIZE = 20

@Composable
internal fun Versions(model: CatalogModel, sheet: Sheet, close: () -> Unit) {
    val job = work()
    var versions by remember { mutableStateOf(emptyList<Stamp>()) }
    var rows by remember { mutableStateOf<List<SavedRow>?>(null) }
    var offset by remember { mutableStateOf(0) }
    val format = remember { SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale.getDefault()) }
    LaunchedEffect(sheet.id) {
        job.run("История недоступна", {
            job.db.withTransaction {
                job.db.prune()
                job.db.versions().list(sheet.id)
            }
        }) { versions = it }
    }
    SheetPanel(
        onDismissRequest = { if (!job.busy) close() },
        title = { Text("История · " + sheet.name) },
        text = {
            val people = rows
            if (people == null) {
                LazyColumn {
                    if (versions.isEmpty()) item { Text(if (job.busy) "Загрузка…" else "История пуста") }
                    items(versions.size) { i ->
                        val stamp = versions[i]
                        MenuLine(R.drawable.ic_calendar, format.format(stamp.time) + " · № " + stamp.id) {
                            job.run("Версия недоступна", {
                                job.db.withTransaction { job.db.versions().read(stamp.id, sheet.id) }
                            }) { rows = it }
                        }
                    }
                }
            } else {
                VersionPage(people, offset) { offset = it }
            }
        },
        dismissButton = {
            FormButton({
                if (rows == null) close()
                rows = null
                offset = 0
            }, enabled = !job.busy, icon = R.drawable.ic_back) {
                Text("Назад")
            }
        },
        confirmButton = {
            val people = rows
            if (people != null) {
                Action({
                    job.run("Копия не создана", {
                        Importer(job.context, job.db).load(listOf(Group(sheet.name, people)), sheet.folderId)
                    }) {
                        model.open(sheet.folderId)
                        close()
                    }
                }, Icons.Default.Check, !job.busy) { Text("Восстановить копию") }
            }
        }
    )
}

@Composable
private fun VersionPage(rows: List<SavedRow>, offset: Int, move: (Int) -> Unit) {
    Column {
        Row {
            InlineAction(
                icon = R.drawable.ic_back,
                onClick = { move(offset - PAGE_SIZE) },
                enabled = offset > 0
            ) { Text("Ранее") }
            InlineAction(
                icon = R.drawable.ic_calendar,
                onClick = { move(offset + PAGE_SIZE) },
                enabled = offset + PAGE_SIZE < rows.size
            ) { Text("Далее") }
        }
        LazyColumn {
            item { Text("Имя · 5 / 4 / 3 / 2 / 1 / О / Н") }
            items(rows.drop(offset).take(PAGE_SIZE).size) {
                val row = rows[offset + it]
                Text(row.name + " · " + row.counts.values().joinToString(" / "))
            }
        }
    }
}

private fun Work.saveArchive(uri: Uri, transfer: Transfer, secure: Boolean, password: String, close: () -> Unit) {
    run("Откройте все защищённые папки и проверьте свободное место.", {
        require(validSecret(secure, password))
        checkNotNull(context.contentResolver.openOutputStream(uri, "wt")).use {
            transfer.export(it, if (secure) password else "")
        }
    }) {
        toast("Архив сохранён")
        close()
    }
}

@Composable
private fun ExchangeMenu(model: CatalogModel, ui: Browser, close: () -> Unit, select: (Mode) -> Unit) {
    val page = model.directory
    val all = page.folders.map { it.id }.toSet() + page.cards.map { -it.sheet.id }
    fun action(block: () -> Unit) {
        close()
        block()
    }
    SheetPanel(close, { Text("Действия") }, {}, {
        Column(androidx.compose.ui.Modifier.verticalScroll(rememberScrollState())) {
            if (all.isNotEmpty()) MenuLine(R.drawable.ic_check, "Выбрать все") { action { ui.selected = all } }
            MenuLine(R.drawable.ic_grid, "Вид") { action { ui.popup = Popup.View } }
            if (page.bin) {
                MenuLine(R.drawable.ic_trash, "Очистить корзину", all.isNotEmpty()) {
                    action {
                        ui.selected = all
                        ui.popup = Popup.Erase
                    }
                }
            } else {
                MenuLine(R.drawable.ic_sort, "Сортировка") { action { ui.popup = Popup.Sort } }
                MenuLine(R.drawable.ic_new_folder, "Создать папку") { action { ui.name(true) } }
                MenuLine(R.drawable.ic_import, "Загрузить") { action { select(Mode.Load) } }
                MenuLine(R.drawable.ic_share, "Поделиться", page.cards.isNotEmpty()) { action { select(Mode.Share) } }
                if (page.folder == null) {
                    MenuLine(R.drawable.ic_backup, Mode.Save.label) { action { select(Mode.Save) } }
                    MenuLine(R.drawable.ic_restore, Mode.Restore.label) { action { select(Mode.Restore) } }
                    MenuLine(R.drawable.ic_person, "Пример и тема") { action { model.options = true } }
                }
            }
        }
    })
}
