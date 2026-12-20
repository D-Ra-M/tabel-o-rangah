package ru.dram.tabel.nativeapp

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Locale

internal class EditorUi {
    var portrait by mutableStateOf<EditorRow?>(null)
    var selecting by mutableStateOf(false)
    var selection by mutableStateOf(emptySet<Long>())
    var removing by mutableStateOf(emptySet<Long>())
    var title by mutableStateOf(false)
    var naming by mutableStateOf(false)
    var target by mutableStateOf<EditorRow?>(null)
    var query by mutableStateOf<String?>(null)
    var full by mutableStateOf(false)

    fun backAction(
        session: EditorSession,
        ime: Boolean,
        hide: () -> Unit,
        close: () -> Unit,
    ): () -> Unit {
        return {
            when {
                ime || session.activeRow != null -> hide()
                selecting -> cancelSelection()
                query != null -> query = null
                full -> full = false
                !session.busy && !session.failed -> close()
            }
        }
    }

    fun toggle(id: Long) {
        selection = if (id in selection) selection - id else selection + id
    }

    fun delete(ids: Set<Long>) {
        removing = ids
    }

    fun rename(row: EditorRow?) {
        target = row
        naming = true
    }

    fun cancelSelection() {
        selecting = false
        selection = emptySet()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EditorScreen(session: EditorSession, close: () -> Unit) {
    val ui = remember(session) { EditorUi() }
    val manager = LocalFocusManager.current
    val ime = WindowInsets.isImeVisible
    val scroll = remember(session, ui.query != null, ui.full) { TitleScroll() }
    val hide = {
        manager.clearFocus()
        session.editing = false
        session.refresh()
    }
    val back = ui.backAction(session, ime, hide, close)
    BackHandler { back() }
    var wasVisible by remember { mutableStateOf(false) }
    LaunchedEffect(ime) {
        if (wasVisible && !ime) hide()
        wasVisible = ime
    }
    Column(
        Modifier.fillMaxSize().nestedScroll(scroll).pointerInput(manager) {
            detectTapGestures { manager.clearFocus() }
        }.safeDrawingPadding().imePadding().padding(horizontal = 10.dp)
    ) {
        if (!ui.full && ui.query == null && !ime) {
            scroll.Title { TableSummary(session, ui) }
        }
        EditorHeading(ui, session, back, scroll.collapsed || ime || ui.query != null)
        Participants(session, ui, Modifier.weight(1f))
        when {
            ime -> Action(hide, Icons.Default.KeyboardArrowDown, secondary = true) { Text("Свернуть клавиатуру") }
            ui.selecting -> RowSelection(ui, session)
            else -> EditorActions(session, ui)
        }
    }
    PhotoPicker(session, ui)
    if (ui.title) SheetTitle(session) { ui.title = false }
    if (ui.naming) NameParticipant(session, ui)
    if (ui.removing.isNotEmpty()) ConfirmRemoval(session, ui)
}

@Composable
private fun Participants(session: EditorSession, ui: EditorUi, modifier: Modifier) {
    val state = rememberLazyListState(session.scroll.index, session.scroll.offset)
    DisposableEffect(session) {
        session.thumbnails.attach()
        onDispose {
            session.thumbnails.detach()
            session.scroll.index = state.firstVisibleItemIndex
            session.scroll.offset = state.firstVisibleItemScrollOffset
        }
    }
    val query = ui.query.orEmpty().trim()
    val visible = remember(session.rows, query) {
        if (query.isBlank()) session.rows else session.rows.filter { it.name.contains(query, true) }
    }
    LaunchedEffect(session.added, visible) {
        val id = session.added ?: return@LaunchedEffect
        val index = visible.indexOfFirst { it.id == id }
        if (index >= 0) state.scrollToItem(index)
        session.added = null
    }
    LazyColumn(
        modifier.fillMaxWidth().testTag("participants"),
        state = state,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (visible.isEmpty()) {
            item {
                EmptyNotice(
                    R.drawable.ic_person,
                    if (query.isEmpty()) "Добавьте первую строку" else "Ничего не найдено"
                )
            }
        }
        items(visible, key = { it.id }) { row ->
            val shown by remember(state, row.id) {
                derivedStateOf { state.layoutInfo.visibleItemsInfo.any { it.key == row.id } }
            }
            EditorCard(row, session, ui, shown)
        }
    }
}

@Composable
private fun EditorStatus(session: EditorSession) {
    if (session.failed) {
        Text("Изменения не сохранены. Проверьте файл и свободное место.", color = MaterialTheme.colorScheme.error)
        Row {
            InlineAction(session.repeatSave, icon = R.drawable.ic_restore) { Text("Повторить") }
            if (session.canDismiss) InlineAction(session.dismissError, icon = R.drawable.ic_close) { Text("Отмена") }
        }
    } else {
        Text(
            if (session.busy) "Сохранение…" else "Сохранено на телефоне",
            Modifier.padding(start = 12.dp, bottom = 8.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun EditorActions(session: EditorSession, ui: EditorUi) {
    var menu by remember { mutableStateOf(false) }
    val enabled = !session.busy && !session.failed
    Row(Modifier.padding(vertical = 10.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Box {
            androidx.compose.material3.Surface(
                onClick = { menu = true },
                shape = androidx.compose.foundation.shape.CircleShape,
                modifier = Modifier.size(55.dp)
            ) {
                Box(contentAlignment = Alignment.Center) { Glyph(R.drawable.ic_more, "Действия таблицы") }
            }
            DropdownMenu(menu, {
                menu = false
            }, shape = MaterialTheme.shapes.large, containerColor = MaterialTheme.colorScheme.surface) {
                DropdownMenuItem(
                    leadingIcon = { Glyph(R.drawable.ic_expand) },
                    text = { Text(if (ui.full) "Обычный режим" else "На весь экран") },
                    onClick = {
                        menu = false
                        ui.full = !ui.full
                    }
                )
                DropdownMenuItem(
                    leadingIcon = { Glyph(R.drawable.ic_trash) },
                    text = { Text("Удалить строки") },
                    enabled = enabled && session.rows.isNotEmpty(),
                    onClick = {
                        menu = false
                        ui.selecting = true
                    }
                )
                DropdownMenuItem(
                    leadingIcon = { Glyph(R.drawable.ic_clear) },
                    colors = androidx.compose.material3.MenuDefaults.itemColors(
                        textColor = MaterialTheme.colorScheme.error,
                        leadingIconColor = MaterialTheme.colorScheme.error
                    ),
                    text = { Text("Очистить таблицу") },
                    enabled = enabled && session.rows.isNotEmpty(),
                    onClick = {
                        menu = false
                        ui.delete(session.rows.map { it.id }.toSet())
                    }
                )
            }
        }
        Action({ ui.rename(null) }, Icons.Default.Add, enabled = enabled) { Text("Добавить строку") }
    }
}

@Composable
private fun RowSelection(ui: EditorUi, session: EditorSession) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Выбрано ${ui.selection.size}", Modifier.weight(1f))
        IconButton(
            onClick = { ui.delete(ui.selection) },
            enabled = ui.selection.isNotEmpty() && !session.busy && !session.failed
        ) {
            Glyph(R.drawable.ic_trash, "Удалить выбранные")
        }
        IconButton(onClick = ui::cancelSelection) { Glyph(R.drawable.ic_close, "Отмена") }
    }
}

@Composable
private fun NameParticipant(session: EditorSession, ui: EditorUi) {
    var name by remember { mutableStateOf(ui.target?.name.orEmpty()) }
    val close = { ui.naming = false }
    SheetPanel(
        onDismissRequest = close,
        title = { Text("Имя участника") },
        text = {
            FormField(name, { if (it.length <= PERSON_LIMIT) name = it })
        },
        confirmButton = {
            FormButton(
                enabled = name.isNotBlank() && !session.busy && !session.failed,
                onClick = {
                    session.name(ui.target, name)
                    ui.query = null
                    close()
                }
            ) { Text("Сохранить") }
        },
        dismissButton = { FormButton(onClick = close, icon = R.drawable.ic_close) { Text("Отмена") } }
    )
}

@Composable
private fun ConfirmRemoval(session: EditorSession, ui: EditorUi) {
    val close = { ui.removing = emptySet<Long>() }
    SheetPanel(
        onDismissRequest = close,
        title = { Text(if (ui.removing.size == session.rows.size) "Очистить таблицу?" else "Удалить строки?") },
        text = { Text("Выбрано ${ui.removing.size}. Строки и их фотографии будут удалены безвозвратно.") },
        confirmButton = {
            FormButton(icon = R.drawable.ic_trash, enabled = !session.busy && !session.failed, onClick = {
                session.remove(ui.removing)
                ui.cancelSelection()
                close()
            }) { Text("Удалить") }
        },
        dismissButton = { FormButton(onClick = close, icon = R.drawable.ic_close) { Text("Отмена") } }
    )
}

@Composable
private fun TableSummary(session: EditorSession, ui: EditorUi) {
    val format = remember { SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()) }
    val sheet = session.sheet
    Column(
        Modifier.fillMaxWidth().padding(top = 28.dp, bottom = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            sheet.name,
            Modifier.clip(MaterialTheme.shapes.medium).clickable { ui.title = true }.padding(8.dp),
            style = MaterialTheme.typography.headlineMedium,
            maxLines = 2
        )
        Text(
            "Создано ${format.format(sheet.createdAt)} · Изменено ${format.format(sheet.updatedAt)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun EditorHeading(ui: EditorUi, session: EditorSession, back: () -> Unit, compact: Boolean) {
    if (!ui.full) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = back) { Glyph(R.drawable.ic_back, "Назад") }
            Text(
                if (compact) session.sheet.name else "",
                Modifier.weight(1f).clip(MaterialTheme.shapes.medium)
                    .clickable(enabled = compact) { ui.title = true }.padding(6.dp),
                maxLines = 2,
                style = MaterialTheme.typography.titleLarge
            )
            IconButton(onClick = { ui.query = if (ui.query == null) "" else null }) {
                Glyph(R.drawable.ic_search, "Поиск")
            }
        }
    }
    EditorStatus(session)
    ui.query?.let {
        FormField(
            it,
            { ui.query = it },
            placeholder = { Text("Имя участника") }
        )
    }
}

@Composable
private fun SheetTitle(session: EditorSession, close: () -> Unit) {
    var title by remember { mutableStateOf(session.sheet.name) }
    SheetPanel(
        onDismissRequest = close,
        title = { Text("Название таблицы") },
        text = { FormField(title, { if (it.length <= NAME_LIMIT) title = it }) },
        confirmButton = {
            FormButton(
                enabled = title.isNotBlank() && !session.busy && !session.failed,
                onClick = {
                    session.renameSheet(title)
                    close()
                }
            ) { Text("Сохранить") }
        },
        dismissButton = { FormButton(onClick = close, icon = R.drawable.ic_close) { Text("Отмена") } }
    )
}
