package ru.dram.tabel.nativeapp

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.launch

private const val GRID_UNITS = 6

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
                FolderDrawer(model, hide)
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
            Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(horizontal = 14.dp)) {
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
private fun SelectionBar(model: CatalogModel, ui: Browser) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("Выбрано ${ui.selected.size}", Modifier.weight(1f))
        if (model.directory.bin) {
            IconButton(onClick = {
                model.change(ui.selected, Operation.Restore)
                ui.clear()
            }) {
                Glyph(R.drawable.ic_restore, "Восстановить")
            }
        } else {
            IconButton(onClick = { ui.popup = Popup.Move }) { Glyph(R.drawable.ic_folder, "Переместить") }
        }
        IconButton(onClick = { ui.popup = if (model.directory.bin) Popup.Erase else Popup.Trash }) {
            Icon(painterResource(R.drawable.ic_trash), "Удалить", tint = MaterialTheme.colorScheme.error)
        }
        IconButton(onClick = ui::clear) { Glyph(R.drawable.ic_close, "Отмена") }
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
    val groups = remember(list, sheets) { groupDays(list, sheets.order) }
    val state = rememberLazyGridState()
    LazyVerticalGrid(
        columns = GridCells.Fixed(GRID_UNITS),
        state = state,
        modifier = modifier.fillMaxWidth().padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (list.isEmpty() && !model.busy) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Empty(page, query)
            }
        }
        groups.forEach { (day, group) ->
            if (day.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        day,
                        Modifier.padding(start = 8.dp, top = 8.dp),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            items(group, key = { it.id }, span = {
                val layout = if (it.folder != null) folders else sheets
                GridItemSpan(if (!layout.grid) maxLineSpan else if (it.folder != null) 2 else GRID_UNITS / 2)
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
private fun Empty(page: Directory, query: String) {
    val label = when {
        query.isNotEmpty() -> "Ничего не найдено"
        page.bin -> "Корзина пуста"
        else -> "Здесь пока нет таблиц"
    }
    EmptyNotice(if (page.bin) R.drawable.ic_trash else R.drawable.ic_table, label)
}

@Composable
private fun BottomActions(model: CatalogModel, ui: Browser) {
    val page = model.directory
    if (ui.selected.isNotEmpty()) {
        SelectionBar(model, ui)
    } else if (!page.bin) {
        CreateButton(model, ui)
    }
}

@Composable
private fun FolderDrawer(model: CatalogModel, hide: () -> Unit) {
    ModalDrawerSheet(drawerContainerColor = MaterialTheme.colorScheme.surface) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.foundation.layout.Box(Modifier.weight(1f)) { Heading("Папки") }
                IconButton(onClick = hide) { Glyph(R.drawable.ic_close, "Закрыть") }
            }
            Tree(model.directory.tree, emptySet(), Modifier.weight(1f)) {
                model.open(it)
                hide()
            }
            androidx.compose.material3.Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceVariant
            ) {
                MenuLine(R.drawable.ic_trash, "Корзина") {
                    model.open(null, true)
                    hide()
                }
            }
        }
    }
}
