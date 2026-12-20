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
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
    0xFF55BB83, 0xFF9391ED, 0xFFEF945D, 0xFFE77391, 0xFF5FAADE,
    0xFFFFB9C9, 0xFFFFAFB0, 0xFFFFC399, 0xFFFFE290, 0xFFBCE589,
    0xFF83E3D3, 0xFFED65AB, 0xFFEA5656, 0xFFF47932, 0xFFE9BB47,
    0xFF85BD43, 0xFF22B8A7, 0xFF92D8FF, 0xFF7097FF, 0xFF8166E3,
    0xFFC68AE9, 0xFFB68D75, 0xFF97A8B8, 0xFF328EB5, 0xFF375FC9,
    0xFF654DB6, 0xFFAA52BC, 0xFF94604B, 0xFF66798E,
).map { Color(it) }

internal enum class Popup { View, Sort, Actions, Versions, Name, Move, Trash, Erase }

internal class Browser {
    var selected by mutableStateOf(emptySet<Long>())
    var popup by mutableStateOf<Popup?>(null)
    var target by mutableStateOf<Item?>(null)
    var folder by mutableStateOf(false)
    var query by mutableStateOf<String?>(null)

    fun canGoBack(page: Directory) = page.folder != null || page.bin || selected.isNotEmpty() || query != null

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
            SheetPanel(
                onDismissRequest = close,
                title = { Text(if (erase) "Удалить навсегда?" else "Переместить в корзину?") },
                text = {
                    Text(
                        "Выбрано ${ui.selected.size}. " +
                            if (erase) "Восстановить содержимое нельзя." else "Восстановление доступно 30 дней."
                    )
                },
                confirmButton = {
                    FormButton(icon = R.drawable.ic_trash, onClick = {
                        model.change(ui.selected, if (erase) Operation.Erase else Operation.Trash)
                        ui.clear()
                    }) { Text("Удалить") }
                },
                dismissButton = { FormButton(onClick = close, icon = R.drawable.ic_close) { Text("Отмена") } }
            )
        }
        null -> Unit
    }
}

@Composable
private fun Actions(model: CatalogModel, ui: Browser) {
    val item = ui.target ?: return
    SheetPanel(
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
    SheetPanel(
        onDismissRequest = close,
        title = { Text(if (view) "Вид" else "Сортировка") },
        confirmButton = { FormButton(onClick = close) { Text("Готово") } },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 12.dp)
                        .background(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.large).padding(4.dp)
                ) {
                    listOf("Таблицы", "Папки").forEachIndexed { index, label ->
                        val colors = MaterialTheme.colorScheme
                        val active = prefs.value(key) == index
                        Surface(
                            selected = active,
                            onClick = { model.setting(key, index) },
                            modifier = Modifier.weight(1f),
                            shape = MaterialTheme.shapes.large,
                            color = if (active) MaterialTheme.colorScheme.surface else Color.Transparent
                        ) {
                            Text(
                                label,
                                Modifier.padding(vertical = 14.dp),
                                color = if (active) colors.primary else colors.onSurfaceVariant,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                    }
                }
                if (view) {
                    listOf("Список", "Сетка").forEachIndexed { index, name ->
                        Choice(name, current.grid == (index == 1)) { model.setting("grid$folder", index) }
                    }
                } else {
                    SortOptions(folder, current, prefs, model)
                }
            }
        }
    )
}

@Composable
private fun SortOptions(folder: Boolean, current: Layout, prefs: Preferences, model: CatalogModel) {
    Order.entries.filterNot { it == Order.Manual }.forEach { order ->
        val active = current.order == order
        val direction = when {
            order == Order.Name -> if (current.reverse) "Я → А" else "А → Я"
            current.reverse -> "Старые ↑"
            else -> "Новые ↓"
        }
        val toggle: @Composable () -> Unit = {
            androidx.compose.material3.TextButton(
                onClick = { model.setting("reverse$folder", if (current.reverse) 0 else 1) }
            ) { Text(direction) }
        }
        Choice(order.label, active, if (active) toggle else null) {
            model.setting("sort$folder", order.ordinal)
        }
    }
    if (!folder && current.order in listOf(Order.Created, Order.Updated)) {
        val grouped = prefs.value("ungroup") == 0
        Choice("Группировать по дням", grouped) { model.setting("ungroup", if (grouped) 1 else 0) }
    }
}

@Composable
private fun Choice(label: String, selected: Boolean, end: (@Composable () -> Unit)? = null, click: () -> Unit) {
    Surface(
        onClick = click,
        shape = MaterialTheme.shapes.medium,
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
    ) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.width(12.dp))
            val icon = when {
                selected -> R.drawable.ic_check
                label == "Список" -> R.drawable.ic_list
                label == "Сетка" -> R.drawable.ic_grid
                else -> R.drawable.ic_sort
            }
            Icon(painterResource(icon), if (selected) "Выбрано" else null, tint = MaterialTheme.colorScheme.primary)
            Text(
                label,
                Modifier.weight(1f).padding(10.dp),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            end?.invoke()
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
    SheetPanel(
        onDismissRequest = close,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                FormField(name, { if (it.length <= NAME_LIMIT) name = it })
                if (ui.folder) Palette(color) { color = it }
            }
        },
        confirmButton = {
            FormButton(enabled = name.isNotBlank() && !model.busy, onClick = {
                model.saveName(name.trim(), ui.folder, item?.id, color)
                ui.query = null
                ui.clear()
            }) { Text("Сохранить") }
        },
        dismissButton = { FormButton(onClick = close, icon = R.drawable.ic_close) { Text("Отмена") } }
    )
}

private const val SWATCHES = 6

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
                        Glyph(R.drawable.ic_more, "Все цвета")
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
    SheetPanel(
        onDismissRequest = close,
        title = { Text("Куда переместить") },
        text = {
            Column {
                MenuLine(
                    if (create) R.drawable.ic_back else R.drawable.ic_add,
                    if (create) "В существующую" else "Создать папку"
                ) { create = !create }
                if (create) {
                    FormField(
                        name,
                        { if (it.length <= NAME_LIMIT) name = it },
                        placeholder = { Text("Название новой папки") },
                    )
                    Text("Выберите родительскую папку")
                }
                Tree(tree, ids, Modifier.weight(1f, fill = false)) {
                    if (!create || name.isNotBlank()) move(it, if (create) name.trim() else null)
                }
            }
        },
        confirmButton = { FormButton(onClick = close, icon = R.drawable.ic_close) { Text("Отмена") } }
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
