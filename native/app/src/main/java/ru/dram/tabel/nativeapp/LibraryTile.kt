@file:Suppress("MagicNumber")

package ru.dram.tabel.nativeapp

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.dram.tabel.nativeapp.ranking.calculate
import ru.dram.tabel.nativeapp.storage.Folder
import java.text.SimpleDateFormat
import java.util.Locale

@Composable
internal fun FolderArt(folder: Folder, grid: Boolean, locked: Boolean) {
    val color = palette[folder.color]
    Box(contentAlignment = Alignment.Center) {
        Canvas(if (grid) Modifier.size(73.dp, 56.dp) else Modifier.size(42.dp, 33.dp)) {
            val w = size.width
            val h = size.height
            val r = h * 0.16f
            drawRoundRect(color, cornerRadius = CornerRadius(r))
            drawRoundRect(Color.Black.copy(alpha = 0.13f), cornerRadius = CornerRadius(r))
            rotate(-4f) {
                drawRoundRect(Color.White, Offset(w * .08f, h * .12f), Size(w * .84f, h * .7f), CornerRadius(r / 2))
            }
            val front = Path().apply {
                moveTo(0f, r)
                quadraticTo(0f, 0f, r, 0f)
                lineTo(.36f * w, 0f)
                lineTo(.50f * w, .20f * h)
                lineTo(w - r, .20f * h)
                quadraticTo(w, .20f * h, w, .20f * h + r)
                lineTo(w, h - r)
                quadraticTo(w, h, w - r, h)
                lineTo(r, h)
                quadraticTo(0f, h, 0f, h - r)
                close()
            }
            drawPath(front, color)
            drawPath(front, Brush.linearGradient(listOf(Color.White.copy(alpha = .2f), Color.Transparent)))
        }
        if (locked) {
            Icon(
                painterResource(R.drawable.ic_lock),
                "Защищённая папка",
                Modifier.size(19.dp),
                tint = Color.White
            )
        }
    }
}

@Composable
internal fun Preview(card: CardData, grid: Boolean) {
    val colors = MaterialTheme.colorScheme
    val box = if (grid) Modifier.fillMaxWidth().heightIn(min = 96.dp) else Modifier.width(88.dp).heightIn(min = 60.dp)
    Column(
        box.background(colors.primaryContainer, RoundedCornerShape(13.dp)).padding(if (grid) 9.dp else 3.dp),
        verticalArrangement = Arrangement.Center
    ) {
        if (card.closed) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Glyph(R.drawable.ic_lock, label = "Таблица заблокирована")
            }
        } else if (card.size == 0) {
            Text(
                "Пустая таблица",
                Modifier.fillMaxWidth(),
                color = colors.onPrimaryContainer,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                fontSize = 12.sp,
                lineHeight = 12.sp
            )
        }
        if (card.closed) return@Column
        card.preview.forEach { row ->
            val size = 12.sp
            val score = remember(row, card.points) {
                calculate(row.name, row.grades.counts.values(), card.points).score.toString()
            }
            Row(
                Modifier.fillMaxWidth().padding(vertical = 1.dp).semantics(mergeDescendants = true) {
                    contentDescription = row.name.ifBlank { "Без имени" } + ", баллы " + score
                },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    row.name.ifBlank { "—" },
                    Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontSize = size,
                    lineHeight = size * 1.3f,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    score,
                    Modifier.background(
                        colors.surface,
                        RoundedCornerShape(5.dp)
                    ).padding(horizontal = if (grid) 5.dp else 1.dp),
                    color = colors.primary,
                    fontSize = size,
                    lineHeight = size * 1.4f,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun Label(item: Item, page: Directory, grid: Boolean, modifier: Modifier) {
    val card = item.card
    val format = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    Column(modifier) {
        Text(
            item.name,
            Modifier.basicMarquee(Int.MAX_VALUE),
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1
        )
        val info = when {
            card?.closed == true -> "Заблокировано"
            card != null -> format.format(card.sheet.updatedAt) + " · Строк " + card.size
            !grid && !page.bin -> page.totals[item.id]
            else -> null
        }
        if (info != null) {
            Text(
                info,
                Modifier.basicMarquee(Int.MAX_VALUE),
                maxLines = 1,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.sp
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Tile(item: Item, model: CatalogModel, ui: Browser, layout: Layout) {
    val page = model.directory
    val folder = item.folder
    val selected = item.id in ui.selected
    val closed = model.gate.closed(item.id)
    val selectable = canSelect(page, ui, closed)
    val actions = {
        ui.query = null
        ui.target = item
        ui.popup = Popup.Actions
    }
    val presses = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val tap = Modifier.fillMaxWidth().pressFeedback(presses).combinedClickable(
        interactionSource = presses,
        indication = androidx.compose.foundation.LocalIndication.current,
        onLongClick = if (selectable) ({ ui.toggle(item.id) }) else null,
        onClick = {
            when {
                ui.selected.isNotEmpty() -> if (!closed) ui.toggle(item.id)
                page.bin -> actions()
                folder != null -> model.open(folder.id)
                else -> model.show(checkNotNull(item.card).sheet)
            }
        }
    )
    val colors = MaterialTheme.colorScheme
    val small = folder != null && layout.grid
    val background = when {
        selected -> colors.primaryContainer
        small -> Color.Transparent
        else -> colors.surface
    }
    Surface(shape = MaterialTheme.shapes.large, color = background) {
        Column(tap.padding(if (small) 2.dp else 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (layout.grid) EntryArt(item, page, true)
            EntryCaption(item, page, layout.grid, ui, actions)
        }
    }
}

@Composable
private fun EntryArt(item: Item, page: Directory, grid: Boolean) {
    item.card?.let { Preview(it, grid) }
    item.folder?.let { FolderArt(it, grid, page.locks.any { folder -> folder.id == item.id }) }
}

@Composable
private fun EntryCaption(item: Item, page: Directory, grid: Boolean, ui: Browser, actions: () -> Unit) {
    val small = item.folder != null && grid
    if (small) {
        Box(Modifier.fillMaxWidth().height(48.dp), contentAlignment = Alignment.Center) {
            Text(
                item.name,
                Modifier.padding(horizontal = 14.dp).basicMarquee(Int.MAX_VALUE),
                maxLines = 1,
                fontSize = 13.sp
            )
            Box(Modifier.align(Alignment.CenterEnd)) {
                if (item.id in ui.selected) {
                    Glyph(R.drawable.ic_check, Modifier.size(16.dp), label = "Выбрано")
                } else if (ui.selected.isEmpty()) {
                    IconButton(actions, Modifier.size(20.dp, 44.dp)) {
                        Glyph(R.drawable.ic_more, Modifier.size(16.dp), label = "Действия ${item.name}")
                    }
                }
            }
        }
        return
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (!grid) EntryArt(item, page, false)
        Label(item, page, grid, Modifier.weight(1f).padding(start = if (grid) 3.dp else 12.dp))
        if (item.id in ui.selected) {
            Glyph(R.drawable.ic_check, label = "Выбрано")
        } else if (ui.selected.isEmpty()) {
            IconButton(actions, Modifier.size(34.dp, 48.dp)) {
                Glyph(R.drawable.ic_more, Modifier.size(21.dp), label = "Действия ${item.name}")
            }
        }
    }
}

private fun canSelect(page: Directory, ui: Browser, closed: Boolean) =
    !closed && (page.bin || !ui.query.isNullOrBlank())
