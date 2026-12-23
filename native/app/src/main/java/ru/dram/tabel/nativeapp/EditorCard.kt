package ru.dram.tabel.nativeapp

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val labels = listOf("5", "4", "3", "2", "1", "О", "Н")

private const val WIDE = 268
private const val CELL_WIDTH = 56
private const val COMPACT_COLUMNS = 4
private const val GRADES = 5

@Composable
internal fun EditorCard(row: EditorRow, session: EditorSession, ui: EditorUi, shown: Boolean) {
    val manager = LocalFocusManager.current
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Portrait(row, session, shown) { menu ->
                ui.photoMenu = menu
                ui.portrait = row
            }
            Column(Modifier.weight(1f).padding(start = 9.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ParticipantName(row, session, Modifier.weight(1f))
                    if (ui.selecting) {
                        Checkbox(row.id in ui.selection, { ui.toggle(row.id) })
                    } else if (session.activeRow == row.id) {
                        IconButton(onClick = { manager.clearFocus() }) {
                            Glyph(R.drawable.ic_check, Modifier.size(22.dp), label = "Готово: ${row.name}")
                        }
                    } else {
                        IconButton(onClick = { ui.delete(setOf(row.id)) }) {
                            Glyph(R.drawable.ic_trash, Modifier.size(19.dp), label = "Удалить ${row.name}")
                        }
                    }
                }
                Standings(row)
            }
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
private fun ParticipantName(row: EditorRow, session: EditorSession, modifier: Modifier) {
    var draft by remember(row.id, row.name) { mutableStateOf(row.name) }
    var focused by remember { mutableStateOf(false) }
    val manager = LocalFocusManager.current
    val colors = MaterialTheme.colorScheme
    DisposableEffect(row) {
        onDispose {
            if (focused) {
                session.name(row, draft)
                session.focus(row.id, -1, false)
            }
        }
    }
    BasicTextField(
        value = draft,
        onValueChange = { if (it.length <= PERSON_LIMIT) draft = it },
        singleLine = true,
        textStyle = MaterialTheme.typography.titleMedium.copy(color = colors.onSurface),
        cursorBrush = SolidColor(colors.primary),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { manager.clearFocus() }),
        modifier = modifier.clip(MaterialTheme.shapes.medium)
            .background(if (focused) colors.primaryContainer else Color.Transparent)
            .padding(8.dp)
            .onFocusChanged {
                if (focused && !it.isFocused) {
                    session.name(row, draft)
                    draft = row.name
                }
                focused = it.isFocused
                session.focus(row.id, -1, focused)
            }
    )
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
        textStyle = MaterialTheme.typography.bodyMedium.copy(
            color = colors.onSurface,
            textAlign = TextAlign.Center,
            fontSize = if (value.length >= 4) 12.sp else 16.sp
        ),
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
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    label,
                    color = if (index >= GRADES) colors.error else colors.onSurfaceVariant,
                    style = MaterialTheme.typography.labelSmall
                )
                Box(
                    modifier = Modifier.fillMaxWidth().padding(top = 5.dp)
                        .background(
                            if (focus) colors.primaryContainer else colors.surfaceVariant,
                            MaterialTheme.shapes.small
                        )
                        .heightIn(min = 50.dp).padding(vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (value.isEmpty() && !focus) Text("–", color = colors.onSurfaceVariant)
                    field()
                }
            }
        }
    )
}

@Composable
private fun Portrait(row: EditorRow, session: EditorSession, shown: Boolean, choose: (Boolean) -> Unit) {
    val edge = with(LocalDensity.current) { 76.dp.roundToPx() }
    val file = row.photo
    var image by remember(file, shown) { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    LaunchedEffect(file, shown, edge) {
        if (shown && file != null) image = session.thumbnails.load(file, edge)?.asImageBitmap()
    }
    Box {
        Surface(
            modifier = Modifier.size(76.dp, 66.dp).combinedClickable(
                enabled = !session.busy && !session.failed,
                onLongClickLabel = "Действия с фотографией",
                onLongClick = { choose(true) },
                onClick = { choose(file == null) }
            ),
            color = MaterialTheme.colorScheme.primaryContainer,
            shape = MaterialTheme.shapes.medium
        ) {
            val bitmap = image
            if (bitmap == null) {
                Glyph(R.drawable.ic_camera, Modifier.padding(21.dp), label = "Фото ${row.name}")
            } else {
                Image(bitmap, "Фото ${row.name}", contentScale = ContentScale.Crop)
            }
        }
    }
}

@Suppress("MagicNumber")
@Composable
private fun Standings(row: EditorRow) {
    val colors = MaterialTheme.colorScheme
    val medal = row.standing?.medal
    val (plate, ink) = when (medal) {
        1 -> Color(0xFFFFE39A) to Color(0xFF634000)
        2 -> Color(0xFFDCE4EF) to Color(0xFF354965)
        3 -> Color(0xFFFFD0AB) to Color(0xFF71390A)
        else -> colors.surfaceVariant to colors.onSurface
    }
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(9.dp)
    val highlight = if (medal in 1..3) Color.White.copy(alpha = .64f) else Color.Transparent
    val sheen = Brush.linearGradient(listOf(plate, highlight, plate))
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Text(
            "№ " + (row.standing?.place ?: "–"),
            Modifier.background(plate, shape).background(sheen, shape).padding(horizontal = 5.dp, vertical = 4.dp),
            color = ink,
            fontSize = 12.sp
        )
        Text(
            "Оценок ${row.result.count}",
            Modifier.weight(1f, fill = false).background(colors.surfaceVariant, shape)
                .padding(horizontal = 5.dp, vertical = 4.dp),
            color = colors.onSurface,
            textAlign = TextAlign.Center,
            fontSize = 12.sp
        )
        Text(
            "Баллы ${row.result.score}",
            Modifier.background(colors.primaryContainer, shape).padding(horizontal = 5.dp, vertical = 4.dp),
            color = colors.primary,
            fontSize = 12.sp
        )
    }
}
