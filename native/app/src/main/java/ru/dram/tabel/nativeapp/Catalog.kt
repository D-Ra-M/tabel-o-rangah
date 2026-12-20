package ru.dram.tabel.nativeapp

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.launch

private const val GRID_UNITS = 6
private const val ROW_HEIGHT = 84
private const val DRAWER_FRACTION = .82f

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
        val scroll = remember(ui.query != null) { TitleScroll() }
        ModalNavigationDrawer(
            drawerState = drawer,
            gesturesEnabled = drawer.isOpen,
            drawerContent = {
                FolderDrawer(model, hide)
            },
        ) {
            val back = ui.canGoBack(page)
            val navigate = {
                when {
                    drawer.isOpen -> hide()
                    ui.selected.isNotEmpty() -> ui.clear()
                    ui.query != null -> ui.query = null
                    else -> model.open(page.folder?.parentId)
                }
            }
            BackHandler(back || drawer.isOpen) { navigate() }
            val open: () -> Unit = { scope.launch { drawer.open() } }
            Column(
                Modifier.fillMaxSize().nestedScroll(scroll).safeDrawingPadding().imePadding()
                    .then(if (drawer.isClosed) Modifier.openSwipe(open) else Modifier)
                    .padding(horizontal = 14.dp)
            ) {
                scroll.Title { Hero(page, ui) }
                Header(model, ui, if (back) navigate else null, open, scroll.collapsed)
                if (model.failed) {
                    Text(
                        "Операция не выполнена. Повторите попытку.",
                        color = MaterialTheme.colorScheme.error
                    )
                }
                Box(Modifier.weight(1f)) {
                    Contents(model, ui, prefs, Modifier.fillMaxSize())
                    if (ui.selected.isEmpty() && !page.bin) {
                        Box(Modifier.align(Alignment.BottomEnd)) { CreateButton(model, ui) }
                    }
                }
                if (ui.selected.isNotEmpty()) SelectionBar(model, ui)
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
    val list = remember(page, query, folders, sheets) { arranged(page, query, folders, sheets) }
    val cards = remember(list) { list.filter { it.card != null } }
    val directories = remember(list) { list.filter { it.folder != null } }
    val grouped = prefs.value("ungroup") == 0
    val groups = remember(cards, sheets, grouped) {
        groupDays(cards, if (grouped) sheets.order else Order.Manual)
    }
    val movable = query.isEmpty() && !page.bin
    val state = rememberSection(page.cards.size + page.folders.size)
    LazyVerticalGrid(
        columns = GridCells.Fixed(GRID_UNITS),
        state = state,
        contentPadding = PaddingValues(bottom = 84.dp),
        modifier = modifier.fillMaxWidth().padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (directories.isNotEmpty()) {
            item("folders", span = { GridItemSpan(maxLineSpan) }) {
                FolderStrip(directories, folders, model, ui, movable)
            }
        }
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
                GridItemSpan(if (sheets.grid) GRID_UNITS / 2 else maxLineSpan)
            }) { item ->
                Box(
                    Modifier.animateItem().dragTile(item.id, ui, movable) { delta ->
                        drop(cards, item.id, delta, state, model)
                    }
                ) { Tile(item, model, ui, sheets) }
            }
        }
    }
}

@Composable
private fun FolderStrip(list: List<Item>, layout: Layout, model: CatalogModel, ui: Browser, movable: Boolean) {
    val state = rememberSection(list.size)
    val rows = if (layout.grid || list.size == 1) 1 else 2
    LazyHorizontalGrid(
        rows = GridCells.Fixed(rows),
        state = state,
        modifier = Modifier.height(if (layout.grid) 110.dp else (rows * ROW_HEIGHT).dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(list, key = { it.id }) { item ->
            val width = if (layout.grid) 104.dp else 228.dp
            Box(
                Modifier.width(width).animateItem().dragTile(item.id, ui, movable) { delta ->
                    drop(list, item.id, delta, state, model)
                }
            ) { Tile(item, model, ui, layout) }
        }
    }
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
private fun FolderDrawer(model: CatalogModel, hide: () -> Unit) {
    ModalDrawerSheet(Modifier.fillMaxWidth(DRAWER_FRACTION), drawerContainerColor = MaterialTheme.colorScheme.surface) {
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

private fun arranged(page: Directory, query: String, folders: Layout, sheets: Layout): List<Item> {
    val first = folders.arrange(
        page.folders.map { Item(it.id, it.name, folder = it, lastActivity = page.activity[it.id]) }
    )
    val second = sheets.arrange(page.cards.map { Item(-it.sheet.id, it.sheet.name, card = it) })
    return (first + second).filter { it.name.contains(query, true) }
}

@Composable
private fun rememberSection(size: Int): LazyGridState {
    val state = rememberLazyGridState()
    var count by remember { mutableStateOf(size) }
    LaunchedEffect(size) {
        if (size > count) state.animateScrollToItem(0)
        count = size
    }
    return state
}
