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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.Preferences
import kotlinx.coroutines.launch

private const val GRID_UNITS = 6
private const val DRAWER_FRACTION = .86f

@Composable
internal fun Catalog(model: CatalogModel, prefs: Preferences, grid: LazyGridState) {
    val page = model.directory
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val hide = {
        scope.launch { drawer.close() }
        Unit
    }
    key(page.folder?.id, page.sheet?.id, page.bin) {
        val ui = rememberSaveable(saver = browserSaver(page)) { Browser() }
        DrawerFocus(drawer, ui)
        val scroll = remember(ui.query != null) { TitleScroll() }
        ModalNavigationDrawer(
            drawerState = drawer,
            gesturesEnabled = ui.drag.active == null,
            drawerContent = {
                key(drawer.isClosed) { FolderDrawer(model, hide) }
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
                    .dismissSearch { ui.query = null }
                    .padding(horizontal = 14.dp)
            ) {
                scroll.Title { Hero(page, ui) }
                Header(model, ui, if (back) navigate else null, open, scroll.collapsed)
                if (model.failed) {
                    Text(
                        if (model.lockedSelection) {
                            "Сначала откройте защищённые папки и таблицы. Ничего не изменено."
                        } else {
                            "Операция не выполнена. Повторите попытку."
                        },
                        color = MaterialTheme.colorScheme.error
                    )
                }
                Box(Modifier.weight(1f)) {
                    Contents(model, ui, prefs, grid, Modifier.fillMaxSize())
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
        SelectionTools(model, ui, Modifier.weight(1f))
        if (model.directory.bin) {
            PressIcon(onClick = {
                model.change(ui.selected, Operation.Restore)
                ui.clear()
            }) {
                Glyph(R.drawable.ic_restore, label = "Восстановить")
            }
        } else {
            PressIcon(onClick = { ui.popup = Popup.Move }) { Glyph(R.drawable.ic_folder, label = "Переместить") }
        }
        PressIcon(onClick = { ui.popup = if (model.directory.bin) Popup.Erase else Popup.Trash }) {
            Icon(painterResource(R.drawable.ic_trash), "Удалить", tint = MaterialTheme.colorScheme.error)
        }
        PressIcon(onClick = ui::clear) { Glyph(R.drawable.ic_close, label = "Отмена") }
    }
}

@Composable
private fun Contents(
    model: CatalogModel,
    ui: Browser,
    prefs: Preferences,
    grid: LazyGridState,
    modifier: Modifier
) {
    val page = searchPage(model, ui)
    val query = ui.query.orEmpty().trim()
    val folders = prefs.layout(true, page.folder?.id)
    val sheets = prefs.layout(false, page.folder?.id)
    val sorted = remember(page, query, folders, sheets) { arranged(page, query, folders, sheets) }
    val list = ui.drag.display(sorted, model, folders, sheets)
    val cards = remember(list) { list.filter { it.card != null } }
    val directories = remember(list) { list.filter { it.folder != null } }
    val grouped = prefs.value("ungroup") == 0 && !ui.drag.pendingSheets
    val groups = remember(cards, sheets, grouped) {
        groupDays(cards, if (grouped) sheets.order else Order.Manual)
    }
    val movable = query.isEmpty() && !page.bin
    val state = rememberSection(page.cards.size + page.folders.size, grid)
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
            item(span = { GridItemSpan(maxLineSpan) }) { Empty(page, query) }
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
                    if (!movable || model.gate.closed(item.id)) {
                        Modifier
                    } else {
                        Modifier.dragTile(item.id, ui, state) { target ->
                            reordered(cards, item.id, target)?.let { ui.drag.commit(it, model) }
                        }
                    }
                ) { Tile(item, model, ui, sheets) }
            }
        }
    }
}

internal val folderTopPadding = 10.dp
internal val folderIconHeight = 43.dp
internal val folderIconWidth = 56.dp
internal val folderStartPadding = 12.dp
internal val tileActionSize = 48.dp

// The menu centre sits directly below the folder icon’s trailing edge.
private val folderGridWidth = folderStartPadding + folderIconWidth + tileActionSize / 2

@Composable
private fun FolderStrip(list: List<Item>, layout: Layout, model: CatalogModel, ui: Browser, movable: Boolean) {
    val state = key(layout) { rememberSection(list.size, rememberLazyGridState()) }
    val rows = if (layout.grid || list.size == 1) 1 else 2
    val rowHeight = with(LocalDensity.current) {
        val name = MaterialTheme.typography.titleMedium.lineHeight.toDp()
        val details = MaterialTheme.typography.bodySmall.lineHeight.toDp()
        if (layout.grid) {
            folderTopPadding + folderIconHeight + maxOf(tileActionSize, name)
        } else {
            20.dp + maxOf(tileActionSize, name + details)
        }
    }
    LazyHorizontalGrid(
        rows = GridCells.Fixed(rows),
        state = state,
        modifier = Modifier.height(rowHeight * rows + 8.dp * (rows - 1)),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(list, key = { it.id }) { item ->
            val width = if (layout.grid) folderGridWidth else 244.dp
            Box(
                Modifier.width(width).then(
                    if (!movable || model.gate.closed(item.id)) {
                        Modifier
                    } else {
                        Modifier.dragTile(item.id, ui, state) { target ->
                            reordered(list, item.id, target)?.let { ui.drag.commit(it, model) }
                        }
                    }
                )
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
        Column(Modifier.imePadding().padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.foundation.layout.Box(Modifier.weight(1f)) { Heading("Папки") }
                PressIcon(onClick = hide) { Glyph(R.drawable.ic_close, label = "Закрыть") }
            }
            DrawerFolders(model, Modifier.weight(1f)) {
                model.open(it)
                hide()
            }
            DrawerFooter(model, hide)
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
private fun rememberSection(size: Int, state: LazyGridState): LazyGridState {
    var count by remember { mutableIntStateOf(size) }
    LaunchedEffect(size) {
        if (size > count) state.animateScrollToItem(0)
        count = size
    }
    return state
}

@Suppress("MagicNumber")
private fun browserSaver(page: Directory) = Saver<Browser, List<Any>>(
    save = { ui ->
        arrayListOf(ui.popup?.name.orEmpty(), ui.target?.id ?: 0L, ui.folder, ui.query.orEmpty(), ui.everywhere)
    },
    restore = { saved ->
        Browser().apply {
            val id = saved[1] as Long
            folder = saved[2] as Boolean
            query = (saved[3] as String).takeIf { it.isNotEmpty() }
            everywhere = saved[4] as Boolean
            target = page.folders.find { it.id == id }?.let { Item(id, it.name, folder = it) }
                ?: page.cards.find { -it.sheet.id == id && !it.closed }?.let { Item(id, it.sheet.name, card = it) }
            if (saved[0] == Popup.Name.name && (id == 0L || target != null)) {
                popup = Popup.Name
            } else {
                target = null
            }
        }
    }
)
