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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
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
import androidx.compose.runtime.saveable.rememberSaveable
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
    0xFF654DB6, 0xFFAA52BC, 0xFF94604B, 0xFF66798E, 0xFF21877D,
).map { Color(it) }

internal enum class Popup { View, Sort, Actions, Export, Versions, Name, Move, Trash, Erase }

internal class Browser {
    val drag = TileDrag()
    val menuState = mutableStateOf(false)
    var pendingErase by mutableStateOf<Set<Long>?>(null)
    var selected by mutableStateOf(emptySet<Long>())
    var popup by mutableStateOf<Popup?>(null)
    var target by mutableStateOf<Item?>(null)
    var folder by mutableStateOf(false)
    var results by mutableStateOf<Directory?>(null)
    var everywhere by mutableStateOf(false)
    var sharing by mutableStateOf<List<CardData>?>(null)
    var query by mutableStateOf<String?>(null)

    fun canGoBack(page: Directory) = page.folder != null || page.bin || selected.isNotEmpty() || query != null

    fun actionIds() = pendingErase ?: target?.let { setOf(it.id) } ?: selected

    fun dismissMenu() {
        pendingErase = null
        popup = null
        target = null
        menuState.value = false
    }

    val nestedDelete get() = pendingErase != null || target != null

    fun cancelDelete() {
        if (pendingErase != null) {
            pendingErase = null
            menuState.value = true
        }
        popup = target?.let { Popup.Actions }
    }

    fun clear() {
        pendingErase = null
        selected = emptySet()
        popup = null
        target = null
    }

    fun toggle(id: Long) {
        selected = if (id in selected) selected - id else selected + id
    }

    fun name(isFolder: Boolean, item: Item? = null) {
        query = null
        target = item
        folder = isFolder
        popup = Popup.Name
    }
}

@Composable
internal fun CatalogDialog(model: CatalogModel, ui: Browser, prefs: Preferences) {
    val page = model.directory
    val close = { ui.popup = ui.target?.let { Popup.Actions } }
    val ids = ui.actionIds()
    when (ui.popup) {
        Popup.View, Popup.Sort -> DisplayDialog(ui, prefs, model)
        Popup.Name -> NameDialog(ui, model, close)
        Popup.Actions -> Actions(model, ui)
        Popup.Export -> SaveTable(model, ui, close)
        Popup.Versions -> Versions(model, checkNotNull(ui.target?.card).sheet, close, ui::clear)
        Popup.Move -> Destination(
            page.tree.filterNot { it.id in ids },
            model.gate,
            close,
            ui::dismissMenu
        ) { id, name ->
            model.change(ids, Operation.Move, id, name)
            ui.clear()
        }
        Popup.Trash, Popup.Erase -> {
            val nested = ui.nestedDelete
            val erase = ui.popup == Popup.Erase
            SheetPanel(
                onDismissRequest = ui::dismissMenu,
                back = if (nested) ui::cancelDelete else null,
                title = { Text(if (erase) "Удалить навсегда?" else "Переместить в корзину") },
                text = {
                    InfoCard(
                        "Выбрано ${ids.size}. " +
                            if (erase) {
                                "Восстановить содержимое нельзя."
                            } else {
                                "Через 30 дней удаляется всё, включая защищённые данные."
                            }
                    )
                },
                confirmButton = {
                    FormButton(icon = R.drawable.ic_trash, onClick = {
                        model.change(ids, if (erase) Operation.Erase else Operation.Trash)
                        ui.clear()
                    }) { Text("Удалить") }
                },
                dismissButton = { FormButton(onClick = ui::dismissMenu, icon = R.drawable.ic_close) { Text("Отмена") } }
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
                if (model.gate.closed(item.id)) {
                    MenuLine(R.drawable.ic_unlock, "Открыть") {
                        ui.clear()
                        if (item.card != null) model.show(item.card.sheet) else model.open(item.id)
                    }
                    FolderSecurity(item, model, ui)
                    return@Column
                }
                if (model.directory.bin) {
                    FolderSecurity(item, model, ui)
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
                    MenuLine(R.drawable.ic_folder, "Переместить") {
                        ui.popup = Popup.Move
                    }
                    if (item.card != null) {
                        MenuLine(R.drawable.ic_share, "Поделиться") {
                            ui.sharing = listOf(item.card)
                            ui.popup = null
                        }
                        MenuLine(R.drawable.ic_backup, "Сохранить на телефон") { ui.popup = Popup.Export }
                    }
                }
                if (!model.directory.bin) FolderSecurity(item, model, ui)
                Action({
                    ui.popup = if (model.directory.bin) Popup.Erase else Popup.Trash
                }, Icons.Default.Delete, secondary = true) { Text("Удалить", color = MaterialTheme.colorScheme.error) }
            }
        }
    )
}

@Composable
private fun DisplayDialog(ui: Browser, initial: Preferences, model: CatalogModel) {
    val view = ui.popup == Popup.View
    val draft = remember { DisplayDraft(initial) }
    val prefs = draft.prefs
    val key = if (view) "viewTab" else "sortTab"
    val folder = prefs.value(key) == 1
    SheetPanel(
        onDismissRequest = ui::dismissMenu,
        title = { Text(if (view) "Вид" else "Сортировка") },
        confirmButton = {
            FormButton(onClick = {
                model.applyDisplay(draft.changes)
                ui.dismissMenu()
            }) { Text("Готово") }
        },
        back = {
            ui.popup = null
            ui.menuState.value = true
        },
        dismissButton = { FormButton(ui::dismissMenu, icon = R.drawable.ic_close) { Text("Отмена") } },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                DisplayTabs(draft, key)
                androidx.compose.animation.Crossfade(folder, label = "options") { folders ->
                    Column {
                        val parent = model.directory.folder?.id
                        val layout = prefs.layout(folders, parent)
                        if (view) {
                            listOf("Список", "Сетка").forEachIndexed { index, name ->
                                Choice(name, layout.grid == (index == 1)) {
                                    draft.setting(gridKey(folders, parent), index)
                                }
                            }
                        } else {
                            SortOptions(folders, layout, draft)
                        }
                    }
                }
            }
        }
    )
}

@Composable
private fun SortOptions(folder: Boolean, current: Layout, draft: DisplayDraft) {
    Order.entries.filterNot { it == Order.Manual }.forEach { order ->
        val active = current.order == order
        val direction = when {
            order == Order.Name -> if (current.reverse) "Я → А" else "А → Я"
            current.reverse -> "Старые ↑"
            else -> "Новые ↓"
        }
        val toggle: @Composable () -> Unit = {
            androidx.compose.material3.FilledTonalButton(
                onClick = { draft.setting("reverse$folder", if (current.reverse) 0 else 1) }
            ) { Text(direction, style = MaterialTheme.typography.labelMedium) }
        }
        Choice(order.label, active, if (active) toggle else null) {
            draft.setting("sort$folder", order.ordinal)
        }
    }
    if (!folder && current.order in listOf(Order.Created, Order.Updated)) {
        val grouped = draft.prefs.value("ungroup") == 0
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Группировать по дням", Modifier.weight(1f).padding(10.dp))
            androidx.compose.material3.Switch(grouped, { draft.setting("ungroup", if (it) 0 else 1) })
        }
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
    var name by rememberSaveable { mutableStateOf(item?.name.orEmpty()) }
    var color by rememberSaveable { mutableIntStateOf(item?.folder?.color ?: 0) }
    val title = when {
        ui.folder -> "Название папки"
        else -> "Название таблицы"
    }
    SheetPanel(
        top = ui.folder && item == null,
        back = if (ui.target != null) close else null,
        onDismissRequest = ui::dismissMenu,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                FormField(
                    name,
                    { if (it.length <= NAME_LIMIT) name = it },
                    trailingIcon = { Voice { name = it.take(NAME_LIMIT) } }
                )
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
        dismissButton = { FormButton(onClick = ui::dismissMenu, icon = R.drawable.ic_close) { Text("Отмена") } }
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
                        Glyph(R.drawable.ic_more, label = "Все цвета")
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
internal fun Tree(
    tree: List<Folder>,
    modifier: Modifier,
    marked: Long? = -1L,
    gate: FolderGate? = null,
    open: (Long?) -> Unit
) {
    val children = remember(tree) { tree.groupBy { it.parentId } }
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
        items(visible, key = { it.first.id }) { (folder, depth) ->
            Row(
                Modifier.padding(start = (depth.coerceAtMost(SWATCHES) * 12).dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val choose = { gate?.select(folder.id) { open(folder.id) } ?: open(folder.id) }
                Surface(onClick = choose, modifier = Modifier.weight(1f), color = Color.Transparent) {
                    Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                        FolderArt(folder, false, gate?.closed(folder.id) == true)
                        Text(folder.name, Modifier.weight(1f).padding(start = 8.dp))
                        if (marked == folder.id) Glyph(R.drawable.ic_check, label = "Выбрано")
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
private fun Destination(
    tree: List<Folder>,
    gate: FolderGate,
    close: () -> Unit,
    dismiss: () -> Unit,
    move: (Long?, String?) -> Unit
) {
    var marked by rememberSaveable { mutableStateOf<Long?>(-1L) }
    var create by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    SheetPanel(
        onDismissRequest = dismiss,
        back = { if (create) create = false else close() },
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
                }
                Action({ marked = destination(marked, null) }, Icons.Default.Home, secondary = true) {
                    Text("Главная", Modifier.weight(1f))
                    if (marked == null) Glyph(R.drawable.ic_check, label = "Выбрано")
                }
                Tree(tree, Modifier.weight(1f, fill = false), marked, gate) {
                    marked = destination(marked, it)
                }
            }
        },
        dismissButton = { FormButton(onClick = dismiss, icon = R.drawable.ic_close) { Text("Отмена") } },
        confirmButton = {
            FormButton(
                enabled = marked != -1L && (!create || name.isNotBlank()),
                onClick = { move(marked, if (create) name.trim() else null) }
            ) { Text(if (create) "Создать" else "Переместить") }
        }
    )
}

@Composable
private fun FolderSecurity(item: Item, model: CatalogModel, ui: Browser) {
    val folder = item.folder ?: ru.dram.tabel.nativeapp.storage.Folder(item.name, id = item.id)
    val locked = model.directory.locks.any { it.id == item.id }
    if (!model.directory.bin || locked) {
        fun start(action: GateAction) {
            ui.clear()
            model.gate.request = Challenge(folder, action) {
                ui.target = item
                ui.popup = Popup.Actions
            }
        }
        MenuLine(R.drawable.ic_lock, if (locked) "Пароль" else "Установить пароль") {
            start(if (locked) GateAction.Manage else GateAction.Create)
        }
    }
}
