package ru.dram.tabel.nativeapp

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.Preferences
import ru.dram.tabel.nativeapp.storage.Folder

@Suppress("MagicNumber") // ARGB folder swatches
internal val palette = listOf(
    0xFF49AD80, 0xFF8272CE, 0xFFED995A, 0xFFDF688B, 0xFF579DDC,
    0xFFEAB849, 0xFF69C2CA, 0xFF69976B, 0xFFBE70C8, 0xFFE77C6E,
    0xFFB4C65A, 0xFF5981B9, 0xFF9B7971, 0xFF94A0AF, 0xFFDB8BAE,
    0xFF67928F, 0xFFAA93EE, 0xFFCDAC7A, 0xFF3BBAA4, 0xFF8A97CD
).map { Color(it) }

internal enum class Popup { View, Sort, Actions, Versions, Name, Move, Trash, Erase }

internal class Browser {
    var selected by mutableStateOf(emptySet<Long>())
    var popup by mutableStateOf<Popup?>(null)
    var target by mutableStateOf<Item?>(null)
    var folder by mutableStateOf(false)
    var query by mutableStateOf<String?>(null)

    fun clear() {
        selected = emptySet()
        popup = null
        target = null
    }

    fun toggle(id: Long) {
        selected = if (id in selected) selected - id else selected + id
    }

    fun name(isFolder: Boolean, item: Item? = null) {
        target = item
        folder = isFolder
        popup = Popup.Name
    }
}

@Composable
internal fun CatalogDialog(model: CatalogModel, ui: Browser, prefs: Preferences) {
    val page = model.directory
    val close = { ui.popup = null }
    when (ui.popup) {
        Popup.View, Popup.Sort -> DisplayDialog(ui.popup == Popup.View, prefs, model, close)
        Popup.Name -> NameDialog(ui, model, close)
        Popup.Actions -> Actions(model, ui)
        Popup.Versions -> Versions(model, checkNotNull(ui.target?.card).sheet, ui::clear)
        Popup.Move -> Destination(page.tree, ui.selected, close) { id, name ->
            model.change(ui.selected, Operation.Move, id, name)
            ui.clear()
        }
        Popup.Trash, Popup.Erase -> {
            val erase = ui.popup == Popup.Erase
            AlertDialog(
                onDismissRequest = close,
                title = { Text(if (erase) "Удалить навсегда?" else "Переместить в корзину?") },
                text = {
                    Text(
                        "Выбрано ${ui.selected.size}. " +
                            if (erase) "Восстановить содержимое нельзя." else "Восстановление доступно 30 дней."
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        model.change(ui.selected, if (erase) Operation.Erase else Operation.Trash)
                        ui.clear()
                    }) { Text("Удалить", color = MaterialTheme.colorScheme.error) }
                },
                dismissButton = { TextButton(onClick = close) { Text("Отмена") } }
            )
        }
        null -> Unit
    }
}

@Composable
private fun Actions(model: CatalogModel, ui: Browser) {
    val item = ui.target ?: return
    AlertDialog(
        onDismissRequest = ui::clear,
        title = { Text(item.name, maxLines = 2) },
        confirmButton = {},
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Action({
                    ui.toggle(item.id)
                    ui.popup = null
                }, Icons.Default.Check, secondary = true) { Text("Выбрать") }
                FolderSecurity(item, model, ui)
                if (model.directory.bin) {
                    Action(
                        {
                            model.change(setOf(item.id), Operation.Restore)
                            ui.clear()
                        },
                        Icons.Default.Refresh,
                        secondary = true
                    ) { Text("Восстановить") }
                } else {
                    if (item.card != null) {
                        Action(
                            { ui.popup = Popup.Versions },
                            Icons.Default.Refresh,
                            secondary = true
                        ) { Text("История") }
                    }
                    Action({ ui.name(item.folder != null, item) }, Icons.Default.Edit, secondary = true) {
                        Text("Переименовать")
                    }
                    Action(
                        {
                            ui.selected = setOf(item.id)
                            ui.popup = Popup.Move
                        },
                        Icons.AutoMirrored.Filled.Send,
                        secondary = true
                    ) { Text("Переместить") }
                }
                Action({
                    ui.selected = setOf(item.id)
                    ui.popup = if (model.directory.bin) Popup.Erase else Popup.Trash
                }, Icons.Default.Delete, secondary = true) { Text("Удалить", color = MaterialTheme.colorScheme.error) }
            }
        }
    )
}

@Composable
private fun DisplayDialog(view: Boolean, prefs: Preferences, model: CatalogModel, close: () -> Unit) {
    val key = if (view) "viewTab" else "sortTab"
    val folder = prefs.value(key) == 1
    val current = prefs.layout(folder)
    AlertDialog(
        onDismissRequest = close,
        title = { Text(if (view) "Вид" else "Сортировка") },
        confirmButton = { TextButton(onClick = close) { Text("Готово") } },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Row {
                    listOf("Таблицы", "Папки").forEachIndexed { index, label ->
                        FilterChip(prefs.value(key) == index, { model.setting(key, index) }, { Text(label) })
                    }
                }
                if (view) {
                    listOf("Список", "Сетка").forEachIndexed { index, name ->
                        Choice(name, prefs.value("grid$folder") == index) { model.setting("grid$folder", index) }
                    }
                } else {
                    Order.entries.filterNot { folder && it == Order.Updated }.forEach { order ->
                        Choice(order.label, current.order == order) { model.setting("sort$folder", order.ordinal) }
                    }
                    if (current.order != Order.Manual) {
                        Choice("Обратный порядок", current.reverse) {
                            model.setting("reverse$folder", if (current.reverse) 0 else 1)
                        }
                    }
                }
            }
        }
    )
}

@Composable
private fun Choice(label: String, selected: Boolean, click: () -> Unit) {
    Surface(
        onClick = click,
        shape = MaterialTheme.shapes.medium,
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
    ) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.width(12.dp))
            Text(label, Modifier.weight(1f))
            if (selected) Icon(Icons.Default.Check, "Выбрано")
        }
    }
}

@Composable
private fun NameDialog(ui: Browser, model: CatalogModel, close: () -> Unit) {
    val item = ui.target
    var name by remember { mutableStateOf(item?.name.orEmpty()) }
    var color by remember { mutableIntStateOf(item?.folder?.color ?: 0) }
    val title = when {
        ui.folder -> "Название папки"
        else -> "Название таблицы"
    }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(name, { if (it.length <= NAME_LIMIT) name = it }, singleLine = true)
                if (ui.folder) Palette(color) { color = it }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank() && !model.busy, onClick = {
                model.saveName(name.trim(), ui.folder, item?.id, color)
                ui.query = null
                ui.clear()
            }) { Text("Сохранить") }
        },
        dismissButton = { TextButton(onClick = close) { Text("Отмена") } }
    )
}

private const val SWATCHES = 5

@Composable
private fun Palette(selected: Int, choose: (Int) -> Unit) {
    var expanded by remember { mutableStateOf(selected >= SWATCHES - 1) }
    val indices = if (expanded) palette.indices.toList() else (0 until SWATCHES).toList()
    indices.chunked(SWATCHES).forEach { group ->
        Row {
            group.forEach { index ->
                val more = !expanded && index == SWATCHES - 1
                IconButton(modifier = Modifier.weight(1f), onClick = {
                    if (more) expanded = true else choose(index)
                }) {
                    if (more) {
                        Icon(Icons.Default.MoreVert, "Все цвета")
                    } else {
                        Icon(
                            Icons.Default.Check,
                            "Цвет ${index + 1}",
                            Modifier.background(palette[index], CircleShape).padding(4.dp),
                            tint = if (selected == index) Color.Black else Color.Transparent
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun Tree(tree: List<Folder>, excluded: Set<Long>, modifier: Modifier, open: (Long?) -> Unit) {
    val children = remember(tree, excluded) { tree.filterNot { it.id in excluded }.groupBy { it.parentId } }
    var expanded by remember { mutableStateOf(emptySet<Long>()) }
    val visible = remember(children, expanded) {
        val stack = ArrayDeque(children[null].orEmpty().reversed().map { it to 0 })
        buildList {
            while (stack.isNotEmpty()) {
                val (node, depth) = stack.removeLast()
                add(node to depth)
                if (node.id in expanded) {
                    children[node.id].orEmpty().asReversed().forEach {
                        stack.addLast(it to depth + 1)
                    }
                }
            }
        }
    }
    LazyColumn(modifier) {
        item { Action({ open(null) }, Icons.Default.Home, secondary = true) { Text("Главная") } }
        items(visible, key = { it.first.id }) { (folder, depth) ->
            Row(
                Modifier.padding(start = (depth.coerceAtMost(SWATCHES) * 12).dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(onClick = { open(folder.id) }, modifier = Modifier.weight(1f), color = Color.Transparent) {
                    Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(painterResource(R.drawable.folder), null, tint = palette[folder.color])
                        Text(folder.name, Modifier.padding(start = 8.dp))
                    }
                }
                if (children.containsKey(folder.id)) {
                    val active = folder.id in expanded
                    IconButton(onClick = { expanded = if (active) expanded - folder.id else expanded + folder.id }) {
                        Icon(
                            if (active) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                            if (active) "Свернуть" else "Развернуть"
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Destination(tree: List<Folder>, ids: Set<Long>, close: () -> Unit, move: (Long?, String?) -> Unit) {
    var create by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Куда переместить") },
        text = {
            Column {
                TextButton(onClick = { create = !create }) { Text(if (create) "В существующую" else "Создать папку") }
                if (create) {
                    OutlinedTextField(
                        name,
                        { if (it.length <= NAME_LIMIT) name = it },
                        label = { Text("Название новой папки") },
                        singleLine = true
                    )
                    Text("Выберите родительскую папку")
                }
                Tree(tree, ids, Modifier.weight(1f, fill = false)) {
                    if (!create || name.isNotBlank()) move(it, if (create) name.trim() else null)
                }
            }
        },
        confirmButton = { TextButton(onClick = close) { Text("Отмена") } }
    )
}

@Composable
private fun FolderSecurity(item: Item, model: CatalogModel, ui: Browser) {
    item.folder?.let { folder ->
        val locked = model.directory.locks.any { it.id == folder.id }
        if (!model.directory.bin || locked) {
            Action({
                ui.clear()
                val action = if (locked) GateAction.Remove else GateAction.Create
                model.gate.request = Challenge(folder, action)
            }, Icons.Default.Lock, secondary = true) {
                Text(if (locked) "Снять пароль" else "Установить пароль")
            }
        }
    }
}

@Composable
internal fun FolderSymbol(page: Directory, folder: ru.dram.tabel.nativeapp.storage.Folder) {
    if (page.locks.any { it.id == folder.id }) {
        Icon(Icons.Default.Lock, "Защищённая папка", tint = palette[folder.color])
    } else {
        Icon(painterResource(R.drawable.folder), null, tint = palette[folder.color])
    }
}
