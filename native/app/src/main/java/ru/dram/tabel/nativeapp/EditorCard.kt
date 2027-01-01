package ru.dram.tabel.nativeapp

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.ceil

private val labels = listOf("5", "4", "3", "2", "1", "О", "Н")

@Composable
internal fun EditorCard(row: EditorRow, session: EditorSession, ui: EditorUi, shown: Boolean) {
    Panel {
        BoxWithConstraints {
            val inline = fitsBesidePhoto(row, maxWidth)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ParticipantHeader(row, session, ui, inline, shown)
                if (!inline) Standings(row)
                ScoreGrid(row, session, this@BoxWithConstraints.maxWidth)
            }
        }
    }
}

@Composable
private fun fitsBesidePhoto(row: EditorRow, width: Dp): Boolean {
    val measure = rememberTextMeasurer()
    val style = MaterialTheme.typography.bodySmall
    val badges = listOf(placeText(row), countText(row), scoreText(row))
    val textWidth = badges.sumOf { measure.measure(it, style, maxLines = 1).size.width }
    // Portrait, gap, badge padding and two minimum spaces.
    val fixed = 76.dp + 9.dp + 30.dp + 12.dp
    return with(LocalDensity.current) { textWidth.toDp() + fixed <= width }
}

@Composable
private fun ParticipantHeader(row: EditorRow, session: EditorSession, ui: EditorUi, inline: Boolean, shown: Boolean) {
    val manager = LocalFocusManager.current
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
                        Glyph(R.drawable.ic_check, Modifier.size(TabelStyle.buttonIcon), label = "Готово: ${row.name}")
                    }
                } else {
                    IconButton(onClick = { ui.delete(setOf(row.id)) }) {
                        Glyph(R.drawable.ic_trash, Modifier.size(TabelStyle.buttonIcon), label = "Удалить ${row.name}")
                    }
                }
            }
            if (inline) Standings(row)
        }
    }
}

@Composable
private fun ScoreGrid(row: EditorRow, session: EditorSession, width: Dp) {
    val measure = rememberTextMeasurer()
    val style = MaterialTheme.typography.bodyLarge
    val digits = measure.measure("9999", style, maxLines = 1).size.width
    val minimum = with(LocalDensity.current) { ceil(digits.toDp().value).toInt() } + CELL_GAP * 2
    val lines = remember(width, minimum) { editorLines(width.value.toInt(), minimum) }
    lines.forEach { group ->
        val separate = group.first == GRADE_COUNT
        val top = if (separate) (GROUP_GAP - CELL_GAP * 2).dp else 0.dp
        Row(Modifier.fillMaxWidth().padding(top = top), horizontalArrangement = Arrangement.spacedBy(CELL_GAP.dp)) {
            group.forEach { index ->
                if (index == GRADE_COUNT && !separate) Spacer(Modifier.width(CELL_GAP.dp))
                key(row.id, index) {
                    Cell(row, session, index, Modifier.weight(1f), group.first >= GRADE_COUNT)
                }
            }
        }
    }
    if (session.activeRow == row.id && showAttendanceHint(lines, session.activeColumn)) {
        Text("О — опоздание · Н — не был", style = MaterialTheme.typography.bodySmall)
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
private fun Cell(row: EditorRow, session: EditorSession, index: Int, modifier: Modifier, expanded: Boolean) {
    val colors = MaterialTheme.colorScheme
    val manager = LocalFocusManager.current
    var focus by remember { mutableStateOf(false) }
    val last = index == labels.lastIndex
    val description = cellDescription(index, labels[index])
    val label = if (expanded) description else labels[index]
    val value = row.cells[index]
    BasicTextField(
        value = value,
        onValueChange = { session.input(row, index, it) },
        modifier = modifier.onFocusChanged {
            focus = it.isFocused
            session.focus(row.id, index, focus)
        }.semantics { contentDescription = "$description, ${row.name}" },
        textStyle = MaterialTheme.typography.bodyLarge.copy(
            color = colors.onSurface,
            textAlign = TextAlign.Center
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
                    color = if (focus) colors.primary else colors.onSurfaceVariant,
                    fontWeight = if (focus) FontWeight.Bold else FontWeight.Medium,
                    style = MaterialTheme.typography.labelSmall
                )
                Box(
                    modifier = Modifier.fillMaxWidth().padding(top = 5.dp)
                        .background(
                            if (focus) colors.primaryContainer else colors.surfaceVariant,
                            MaterialTheme.shapes.small
                        )
                        .border(
                            if (focus) 2.dp else 1.dp,
                            if (focus) colors.primary else colors.outline,
                            MaterialTheme.shapes.small
                        )
                        .heightIn(min = 50.dp).padding(horizontal = 4.dp, vertical = 6.dp),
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
    val shape = TabelStyle.badgeShape
    val highlight = if (medal in 1..3) Color.White.copy(alpha = .64f) else Color.Transparent
    val sheen = Brush.linearGradient(listOf(plate, highlight, plate))
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            placeText(row),
            Modifier.background(plate, shape).background(sheen, shape).padding(horizontal = 5.dp, vertical = 4.dp),
            color = ink,
            style = MaterialTheme.typography.bodySmall
        )
        Text(
            countText(row),
            Modifier.weight(1f).background(colors.surfaceVariant, shape)
                .padding(horizontal = 5.dp, vertical = 4.dp),
            color = colors.onSurface,
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodySmall
        )
        Text(
            scoreText(row),
            Modifier.weight(1f).background(colors.primaryContainer, shape)
                .padding(horizontal = 5.dp, vertical = 4.dp),
            color = colors.primary,
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodySmall
        )
    }
}
