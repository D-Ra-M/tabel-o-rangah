package ru.dram.tabel.nativeapp

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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

internal enum class Mode(val label: String) {
    Export("Сохранить на телефон"),
    Load("Загрузить"), Share("Поделиться"), Save("Сохранить архив"), Restore("Восстановить из архива")
}

internal class Work(val context: Context, val scope: CoroutineScope, val toast: (String) -> Unit) {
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
            } catch (failure: TransferFailure) {
                toast(failure.reason)
            } catch (_: Exception) {
                toast(error)
            } finally {
                busy = false
            }
        }
    }
}

@Composable
internal fun work(): Work {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val notify = LocalNotice.current
    return remember(context, notify) { Work(context, scope, notify) }
}

@Composable
internal fun Exchange(model: CatalogModel, ui: Browser, drawer: (() -> Unit)?) {
    val job = work()
    var menu by ui.menuState
    var mode by rememberSaveable { mutableStateOf<Mode?>(null) }
    var groups by remember { mutableStateOf(emptyList<Group>()) }
    val close = {
        ui.sharing = null
        mode = null
        groups = emptyList()
    }
    fun load(uri: Uri) {
        job.run("Проверьте формат и объём данных в файле JSON, XLSX или XLSM", { job.context.groups(uri) }) {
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
    PressIcon({
        ui.query = null
        menu = true
    }, enabled = !job.busy) { Glyph(R.drawable.ic_more, label = "Действия") }
    if (menu) {
        ExchangeMenu(model, ui, drawer, { menu = false }) {
            mode = it
        }
    }
    ui.sharing?.filterNot { it.closed }?.takeIf { it.isNotEmpty() }?.let {
        ShareSelection(model, it, {
            close()
            ui.target?.let { ui.clear() }
        }) {
            close()
            ui.target?.let { ui.popup = Popup.Actions }
        }
    }
    when (mode) {
        Mode.Share, Mode.Export -> ShareSelection(model, null, close, mode == Mode.Export) {
            close()
            menu = true
        }
        Mode.Load -> if (groups.isEmpty()) {
            LoadPrompt(close, {
                close()
                menu = true
            }, job.busy) { picker.launch(arrayOf("*/*")) }
        } else {
            Selection(job, model, groups, close) { groups = emptyList() }
        }
        Mode.Save, Mode.Restore -> ArchiveDialog(job, model, checkNotNull(mode), close)
        null -> Unit
    }
}

@Composable
internal fun CheckLine(label: String, value: Boolean, change: (Boolean) -> Unit) {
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
internal fun Versions(model: CatalogModel, sheet: Sheet, close: () -> Unit, done: () -> Unit) {
    val job = work()
    var versions by remember { mutableStateOf(emptyList<Stamp>()) }
    var rows by remember { mutableStateOf<ru.dram.tabel.nativeapp.storage.HistoryPage?>(null) }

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
        onDismissRequest = { if (!job.busy) done() },
        title = { Text("История · " + sheet.name) },
        text = {
            val people = rows
            if (people == null) {
                LazyColumn {
                    if (versions.isEmpty()) item { Text(if (job.busy) "Загрузка…" else "История пуста") }
                    items(versions.size) { i ->
                        val stamp = versions[i]
                        MenuLine(R.drawable.ic_calendar, format.format(stamp.time)) {
                            job.run("Версия недоступна", {
                                job.db.withTransaction { job.db.versions().page(stamp.id, sheet.id) }
                            }) { rows = it }
                        }
                    }
                }
            } else {
                VersionPage(people.rows)
            }
        },
        back = {
            if (!job.busy) {
                if (rows == null) close()
                rows = null
            }
        },
        dismissButton = { FormButton(done, !job.busy, R.drawable.ic_close) { Text("Отмена") } },
        confirmButton = rows?.let { people ->
            {
                FormButton({
                    job.run("Копия не создана", {
                        val group = Group(sheet.name, people.rows, weights = people.weights)
                        Importer(job.context, job.db).load(listOf(group), sheet.folderId)
                    }) {
                        model.open(sheet.folderId)
                        done()
                    }
                }, !job.busy) { Text("Создать копию") }
            }
        }
    )
}

@Suppress("MagicNumber")
@Composable
private fun VersionPage(rows: List<SavedRow>) {
    val scroll = rememberScrollState()
    Column {
        BoxWithConstraints(Modifier.weight(1f, fill = false)) {
            val minimum = with(androidx.compose.ui.platform.LocalDensity.current) { 40.sp.toDp() }
            val cell = maxOf(minimum, maxWidth / 10)
            val columns = Modifier.horizontalScroll(scroll).width(cell * 7)
            Column {
                HistoryLine("Имя", listOf("5", "4", "3", "2", "1", "О", "Н"), columns, true)
                LazyColumn(Modifier.weight(1f, fill = false)) {
                    if (rows.isEmpty()) item { Text("Пустая таблица", Modifier.padding(12.dp)) }
                    items(rows.size) {
                        val row = rows[it]
                        HistoryLine(row.name, row.counts.values().map { it.toString() }, columns, false)
                    }
                }
            }
        }
        InfoCard("Восстановление создаст копию")
    }
}

@Composable
@Suppress("MagicNumber")
private fun HistoryLine(name: String, values: List<String>, modifier: Modifier, header: Boolean) {
    val colors = MaterialTheme.colorScheme
    val background = if (header) colors.primaryContainer else colors.surface
    Row(
        Modifier.fillMaxWidth().background(background, MaterialTheme.shapes.small).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(name, Modifier.fillMaxWidth(0.3f).padding(start = 4.dp), style = MaterialTheme.typography.labelMedium)
        Row(modifier) {
            values.forEach {
                Text(
                    it,
                    Modifier.weight(1f),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (header) colors.primary else colors.onSurface
                )
            }
        }
    }
    androidx.compose.material3.HorizontalDivider()
}

@Composable
private fun ExchangeMenu(
    model: CatalogModel,
    ui: Browser,
    drawer: (() -> Unit)?,
    close: () -> Unit,
    select: (Mode) -> Unit
) {
    val page = model.directory
    val all = page.folders.map { it.id }.toSet() + page.cards.map { -it.sheet.id }
    fun action(block: () -> Unit) {
        close()
        block()
    }
    SheetPanel(close, { Text("Действия") }, {}, {
        Column(androidx.compose.ui.Modifier.verticalScroll(rememberScrollState())) {
            if (drawer != null) NavigationActions(model, ui, drawer, close)
            MenuLine(R.drawable.ic_grid, "Вид") { action { ui.popup = Popup.View } }
            if (page.bin) {
                MenuLine(R.drawable.ic_trash, "Очистить корзину", all.isNotEmpty()) {
                    action {
                        ui.pendingErase = all
                        ui.popup = Popup.Erase
                    }
                }
            } else {
                MenuLine(R.drawable.ic_sort, "Сортировка") { action { ui.popup = Popup.Sort } }
                MenuLine(R.drawable.ic_import, "Загрузить") { action { select(Mode.Load) } }
                MenuLine(
                    R.drawable.ic_share,
                    "Поделиться",
                    page.cards.isNotEmpty()
                ) { action { select(Mode.Share) } }
                MenuLine(R.drawable.ic_backup, Mode.Export.label, page.cards.isNotEmpty()) {
                    action { select(Mode.Export) }
                }
            }
        }
    })
}
