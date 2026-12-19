package ru.dram.tabel.nativeapp

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.launch
import ru.dram.tabel.nativeapp.ranking.calculate
import ru.dram.tabel.nativeapp.storage.Entry
import java.text.SimpleDateFormat
import java.util.Locale

@Composable
internal fun Catalog(model: CatalogModel) {
    val page = model.directory
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val prefs by model.display.values.collectAsState(emptyPreferences())
    val hide = {
        scope.launch { drawer.close() }
        Unit
    }
    key(page.folder?.id, page.sheet?.id, page.bin) {
        val ui = remember { Browser() }
        ModalNavigationDrawer(
            drawerState = drawer,
            gesturesEnabled = page.sheet == null,
            drawerContent = {
                ModalDrawerSheet {
                    Column(Modifier.padding(16.dp)) {
                        Heading("Папки")
                        Tree(page.tree, emptySet(), Modifier.weight(1f)) {
                            model.open(it)
                            hide()
                        }
                        Action({
                            model.open(null, true)
                            hide()
                        }, Icons.Default.Delete, secondary = true) {
                            Text("Корзина")
                        }
                    }
                }
            },
        ) {
            val nested = page.folder != null || page.sheet != null || page.bin
            val back = nested || ui.selected.isNotEmpty() || ui.query != null
            val navigate = {
                when {
                    drawer.isOpen -> hide()
                    ui.selected.isNotEmpty() -> ui.clear()
                    ui.query != null -> ui.query = null
                    else -> model.open(if (page.sheet != null) page.folder?.id else page.folder?.parentId)
                }
            }
            BackHandler(back || drawer.isOpen) { navigate() }
            Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(horizontal = 12.dp)) {
                Header(model, ui, back, navigate) { scope.launch { drawer.open() } }
                if (model.failed) {
                    Text(
                        "Операция не выполнена. Повторите попытку.",
                        color = MaterialTheme.colorScheme.error
                    )
                }
                Contents(model, ui, prefs, Modifier.weight(1f))
                BottomActions(model, ui)
            }
            CatalogDialog(model, ui, prefs)
        }
    }
}

@Composable
private fun Toolbar(page: Directory, ui: Browser) {
    if (page.sheet != null) return
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (page.bin) {
            Text("Удаление через 30 дней", style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = {
                ui.selected = page.folders.map { it.id }.toSet() + page.cards.map { -it.sheet.id }
                ui.popup = Popup.Erase
            }, enabled = page.folders.isNotEmpty() || page.cards.isNotEmpty()) { Text("Очистить") }
        } else {
            IconButton(onClick = { ui.name(true) }) {
                Icon(painterResource(R.drawable.folder), "Создать папку")
            }
            TextButton(onClick = { ui.popup = Popup.Sort }) { Text("Сортировка") }
            TextButton(onClick = { ui.popup = Popup.View }) { Text("Вид") }
        }
    }
}

@Composable
private fun SelectionBar(model: CatalogModel, ui: Browser) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("Выбрано ${ui.selected.size}", Modifier.weight(1f))
        if (model.directory.bin) {
            IconButton(onClick = {
                model.change(ui.selected, Operation.Restore)
                ui.clear()
            }) {
                Icon(Icons.Default.Refresh, "Восстановить")
            }
        } else {
            IconButton(onClick = { ui.popup = Popup.Move }) { Icon(Icons.AutoMirrored.Filled.Send, "Переместить") }
        }
        IconButton(onClick = { ui.popup = if (model.directory.bin) Popup.Erase else Popup.Trash }) {
            Icon(Icons.Default.Delete, "Удалить", tint = MaterialTheme.colorScheme.error)
        }
        IconButton(onClick = ui::clear) { Icon(Icons.Default.Close, "Отмена") }
    }
}

@Composable
private fun Contents(model: CatalogModel, ui: Browser, prefs: Preferences, modifier: Modifier) {
    val page = model.directory
    val query = ui.query.orEmpty().trim()
    val folders = prefs.layout(true)
    val sheets = prefs.layout(false)
    val list = remember(page, query, folders, sheets) {
        val first = folders.arrange(page.folders.map { Item(it.id, it.name, folder = it) })
        val second = sheets.arrange(page.cards.map { Item(-it.sheet.id, it.sheet.name, card = it) })
        (first + second).filter { it.name.contains(query, true) }
    }
    val rows = page.entries.filter { it.name.contains(query, true) }
    val groups = remember(list, sheets) { groupDays(list, sheets.order) }
    val state = rememberLazyGridState()
    LazyVerticalGrid(
        columns = GridCells.Adaptive(140.dp),
        state = state,
        modifier = modifier.fillMaxWidth().padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (list.isEmpty() && rows.isEmpty() && !model.busy) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Empty(page, query)
            }
        }
        groups.forEach { (day, group) ->
            if (day.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(day, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            items(group, key = { it.id }, span = {
                val layout = if (it.folder != null) folders else sheets
                GridItemSpan(if (layout.grid) 1 else maxLineSpan)
            }) { item ->
                val layout = if (item.folder != null) folders else sheets
                Tile(item, model, ui, layout) {
                    if (layout.order == Order.Manual && query.isEmpty() && !page.bin) {
                        Handle(item.id, state) { target ->
                            reordered(list, item.id, target)?.let(model::reorder)
                        }
                    }
                }
            }
        }
        items(rows, key = { it.grades.participantId }, span = { GridItemSpan(maxLineSpan) }) { row ->
            Panel {
                Score(row)
                MarkButtons(row.grades.counts.values()) { mark ->
                    model.save(row, mark)
                }
            }
        }
    }
}

@Composable
private fun Handle(id: Long, state: LazyGridState, drop: (Long) -> Unit) {
    var delta by remember { mutableStateOf(Offset.Zero) }
    val current by rememberUpdatedState(drop)
    Icon(
        Icons.Default.Menu,
        "Перетащить",
        Modifier.size(48.dp).pointerInput(id) {
            detectDragGestures(onDragStart = { delta = Offset.Zero }, onDragEnd = {
                val items = state.layoutInfo.visibleItemsInfo
                val origin = items.find { it.key == id } ?: return@detectDragGestures
                val x = origin.offset.x + origin.size.width / 2 + delta.x
                val y = origin.offset.y + origin.size.height / 2 + delta.y
                items.filter { it.key is Long }.minByOrNull {
                    kotlin.math.abs(x - it.offset.x - it.size.width / 2) +
                        kotlin.math.abs(y - it.offset.y - it.size.height / 2)
                }?.let { current(it.key as Long) }
                delta = Offset.Zero
            }) { change, amount ->
                change.consume()
                delta += amount
            }
        }.padding(12.dp)
    )
}

@Composable
private fun Score(row: Entry) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(row.name, Modifier.weight(1f), maxLines = 1)
        Text(
            calculate(row.name, row.grades.counts.values()).score.toString(),
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Tile(item: Item, model: CatalogModel, ui: Browser, layout: Layout, handle: @Composable () -> Unit) {
    val page = model.directory
    val folder = item.folder
    val colors = MaterialTheme.colorScheme
    val actions = {
        ui.target = item
        ui.popup = Popup.Actions
    }
    val selected = item.id in ui.selected
    Surface(shape = MaterialTheme.shapes.large, color = if (selected) colors.primaryContainer else colors.surface) {
        Column(
            Modifier.fillMaxWidth().combinedClickable(
                onLongClick = { ui.toggle(item.id) },
                onClick = {
                    when {
                        ui.selected.isNotEmpty() -> ui.toggle(item.id)
                        page.bin -> actions()
                        folder != null -> model.open(folder.id)
                        else -> model.show(checkNotNull(item.card).sheet)
                    }
                }
            ).padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (selected) {
                    Icon(Icons.Default.Check, "Выбрано")
                } else if (folder != null) {
                    Icon(painterResource(R.drawable.folder), null, tint = palette[folder.color])
                }
                Text(item.name, Modifier.weight(1f).padding(start = 4.dp), style = MaterialTheme.typography.titleMedium)
                if (ui.selected.isEmpty()) {
                    IconButton(onClick = actions) { Icon(Icons.Default.MoreVert, "Действия ${item.name}") }
                }
            }
            if (!layout.grid && folder != null && !page.bin) {
                Text(
                    page.totals[folder.id].orEmpty(),
                    color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            item.card?.let { card ->
                card.preview.forEach { Score(it) }
                val format = remember { SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()) }
                Text(
                    "${format.format(card.sheet.updatedAt)} · Строк ${card.size}",
                    color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            handle()
        }
    }
}

@Composable
private fun Header(model: CatalogModel, ui: Browser, back: Boolean, navigate: () -> Unit, menu: () -> Unit) {
    val page = model.directory
    val nested = page.folder != null || page.sheet != null || page.bin
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (back) {
            IconButton(onClick = navigate) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") }
        } else {
            IconButton(onClick = menu) { Icon(Icons.Default.Menu, "Меню") }
        }
        Text(page.title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, maxLines = 2)
        if (!nested) {
            IconButton(onClick = { model.options = true }) { Icon(Icons.Default.Settings, "Пример и тема") }
        }
        IconButton(onClick = { ui.query = if (ui.query == null) "" else null }) {
            Icon(Icons.Default.Search, "Поиск")
        }
    }
    Toolbar(page, ui)
    ui.query?.let {
        OutlinedTextField(
            it,
            { ui.query = it },
            Modifier.fillMaxWidth(),
            singleLine = true,
            placeholder = { Text("Поиск по названию") }
        )
    }
}

@Composable
private fun Empty(page: Directory, query: String) {
    Panel {
        Heading(
            when {
                query.isNotEmpty() -> "Ничего не найдено"
                page.sheet != null -> "Добавьте первую строку"
                page.bin -> "Корзина пуста"
                else -> "Здесь пока пусто"
            }
        )
        if (query.isEmpty() && page.sheet == null && !page.bin) {
            Text(
                "Создайте таблицу или папку для группы."
            )
        }
    }
}

@Composable
private fun BottomActions(model: CatalogModel, ui: Browser) {
    val page = model.directory
    if (ui.selected.isNotEmpty()) {
        SelectionBar(model, ui)
    } else if (!page.bin) {
        Action({ ui.name(false) }, Icons.Default.Add, enabled = !model.busy) {
            Text(if (page.sheet == null) "Создать" else "Добавить строку")
        }
    }
}
