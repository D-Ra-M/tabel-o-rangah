package ru.dram.tabel.nativeapp

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.dram.tabel.nativeapp.security.PrivateFiles
import java.util.UUID

private val labels = listOf("5", "4", "3", "2", "1", "О", "Н")
private val medals = listOf("", "🥇", "🥈", "🥉")
private const val WIDE = 388
private const val CELL_WIDTH = 56
private const val COMPACT_COLUMNS = 4
private const val GRADES = 5

@Composable
internal fun EditorCard(row: EditorRow, session: EditorSession, ui: EditorUi) {
    val colors = MaterialTheme.colorScheme
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Portrait(row, session)
            Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                Text(row.name, Modifier.clickable { ui.rename(row) }, style = MaterialTheme.typography.titleMedium)
                val place = row.standing
                if (place != null) {
                    Text("№ ${place.place} ${medals[place.medal]}", color = colors.onSurfaceVariant)
                }
            }
            if (ui.selecting) {
                Checkbox(row.id in ui.selection, { ui.toggle(row.id) })
            } else {
                IconButton(onClick = { ui.rename(row) }) { Icon(Icons.Default.Edit, "Изменить имя ${row.name}") }
                IconButton(onClick = { ui.delete(setOf(row.id)) }) { Icon(Icons.Default.Delete, "Удалить ${row.name}") }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Оценок ${row.result.count}", color = colors.onSurfaceVariant)
            Text("Баллы ${row.result.score}", color = colors.primary, style = MaterialTheme.typography.titleMedium)
        }
        BoxWithConstraints {
            val width = maxWidth.value / LocalDensity.current.fontScale
            val columns = if (width >= WIDE) labels.size else (width / CELL_WIDTH).toInt().coerceIn(2, COMPACT_COLUMNS)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                labels.indices.chunked(columns).forEach { group ->
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        group.forEach { index ->
                            key(row.id, index) {
                                Cell(row, session, index, Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Cell(row: EditorRow, session: EditorSession, index: Int, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val manager = LocalFocusManager.current
    var focus by remember { mutableStateOf(false) }
    val last = index == labels.lastIndex
    val label = labels[index]
    val value = row.cells[index]
    BasicTextField(
        value = value,
        onValueChange = { session.input(row, index, it) },
        modifier = modifier.onFocusChanged {
            focus = it.isFocused
            session.focus(row.id, index, focus)
        }.semantics { contentDescription = "Оценка $label, ${row.name}" },
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.onSurface, textAlign = TextAlign.Center),
        cursorBrush = SolidColor(colors.primary),
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Number,
            imeAction = if (last) ImeAction.Done else ImeAction.Next,
        ),
        keyboardActions = KeyboardActions(
            onNext = { manager.moveFocus(FocusDirection.Next) },
            onDone = { manager.clearFocus() }
        ),
        decorationBox = { field ->
            Column(
                Modifier.fillMaxWidth().background(
                    if (focus) colors.primaryContainer else colors.onSurface.copy(alpha = 0.06f),
                    MaterialTheme.shapes.small,
                ).padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    label,
                    color = if (index >= GRADES) colors.error else colors.onSurfaceVariant,
                    style = MaterialTheme.typography.labelSmall
                )
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    if (value.isEmpty() && !focus) Text("–", color = colors.onSurfaceVariant)
                    field()
                }
            }
        }
    )
}

@Composable
private fun Portrait(row: EditorRow, session: EditorSession) {
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    val select = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) session.photo(row, uri)
    }
    val file = row.photo
    var image by remember(file) { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    LaunchedEffect(file) {
        if (file != null) {
            image = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = PrivateFiles(context).read(UUID.fromString(file))
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                }.getOrNull()
            }
        }
    }
    Box {
        Surface(
            onClick = { menu = true },
            enabled = !session.busy && !session.failed,
            modifier = Modifier.size(72.dp, 60.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            shape = MaterialTheme.shapes.medium
        ) {
            val bitmap = image
            if (bitmap == null) {
                Icon(Icons.Default.Person, "Фото ${row.name}", Modifier.padding(14.dp))
            } else {
                Image(bitmap, "Фото ${row.name}", contentScale = ContentScale.Crop)
            }
        }
        DropdownMenu(menu, { menu = false }) {
            DropdownMenuItem(
                text = { Text(if (file == null) "Выбрать фото" else "Заменить фото") },
                onClick = {
                    menu = false
                    select.launch("image/*")
                }
            )
            if (file != null) {
                DropdownMenuItem(text = { Text("Убрать фото") }, onClick = {
                    menu = false
                    session.photo(row, null)
                })
            }
        }
    }
}
