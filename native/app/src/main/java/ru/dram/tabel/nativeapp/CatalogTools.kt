package ru.dram.tabel.nativeapp

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Checkbox
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
internal fun SearchField(ui: Browser, page: Directory) {
    FormField(
        ui.query.orEmpty(),
        { ui.query = it },
        focus = true,
        trailingIcon = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (page.folder != null && !page.bin) {
                    TextButton({ ui.everywhere = !ui.everywhere }) {
                        Text(if (ui.everywhere) "Везде" else "В папке")
                    }
                }
                Voice { ui.query = it }
            }
        },
        placeholder = { Text("Поиск") }
    )
}

private const val SEARCH_DELAY = 150L

@Composable
internal fun searchPage(model: CatalogModel, ui: Browser): Directory {
    val page = model.directory
    val term = ui.query.orEmpty().trim()
    val global = !page.bin && term.isNotEmpty() && (page.folder == null || ui.everywhere)
    LaunchedEffect(page, term, global) {
        ui.results = null
        if (global) {
            kotlinx.coroutines.delay(SEARCH_DELAY)
            ui.results = model.search(page, term)
        }
    }
    return if (global) ui.results ?: page.copy(cards = emptyList(), folders = emptyList()) else page
}

@Composable
internal fun SelectionTools(model: CatalogModel, ui: Browser, modifier: Modifier) {
    val page = ui.results ?: model.directory
    val query = ui.query.orEmpty().trim()
    val cards = page.cards.filter { it.sheet.name.contains(query, true) }
    val all = page.folders.filter { it.name.contains(query, true) }.map { it.id }.toSet() + cards.map { -it.sheet.id }
    val available = all.filterNot(model.gate::closed).toSet()
    val selected = cards.filter { !it.closed && -it.sheet.id in ui.selected }
    Checkbox(available.isNotEmpty() && available == ui.selected, {
        ui.selected = if (it) available else emptySet()
    })
    Text("Выбрано ${ui.selected.size}", modifier, style = MaterialTheme.typography.labelLarge)
    if (!page.bin) {
        IconButton(
            onClick = { ui.sharing = selected },
            enabled = selected.isNotEmpty() && selected.size == ui.selected.size
        ) { Glyph(R.drawable.ic_share, label = "Поделиться") }
    }
}

@Composable
internal fun ShareSelection(
    model: CatalogModel,
    selection: List<CardData>?,
    done: () -> Unit,
    save: Boolean = false,
    close: () -> Unit
) {
    val job = work()
    val cards = selection ?: model.directory.cards
    val choice = remember(selection) { TableChoice(cards, selection != null) }
    choice.cards = cards
    choice.unlock = { id -> model.gate.select(-id) { choice.picked = choice.picked + id } }
    val picked = choice.picked.intersect(choice.all)
    val label = if (save) Mode.Export.label else Mode.Share.label
    SheetPanel(
        onDismissRequest = { if (!job.busy) done() },
        title = { Text(if (choice.single) label else "$label · ${picked.size}") },
        text = { TableList(choice) },
        back = { if (!job.busy) close() },
        dismissButton = { FormButton(done, !job.busy, R.drawable.ic_close) { Text("Отмена") } },
        canHide = { !job.busy },
        confirmButton = {
            if (save) {
                ExportButton(job, model, choice, done)
            } else {
                ShareButton(job, choice, done)
            }
        }
    )
}

@Composable
private fun ShareButton(job: Work, choice: TableChoice, done: () -> Unit) {
    val cards = choice.cards
    val picked = choice.picked.intersect(choice.all)
    FormButton({
        val sheets = cards.map { it.sheet }.filter { it.id in picked }
        val include = choice.photos.intersect(picked)
        job.run("Не удалось подготовить файлы", { job.context.sendTables(job.db, sheets, include) }) {
            job.context.startActivity(Intent.createChooser(it, "Поделиться"))
            done()
        }
    }, picked.isNotEmpty() && !job.busy, R.drawable.ic_share) { Text("Поделиться") }
}

@Composable
internal fun ShareCard(card: CardData, choice: TableChoice, available: Boolean) {
    val id = card.sheet.id
    val checked = !card.closed && id in choice.picked
    val photos = !card.closed && id in choice.photos
    val pick = { value: Boolean -> choice.picked = if (value) choice.picked + id else choice.picked - id }
    val set = { value: Boolean -> choice.photos = if (value) choice.photos + id else choice.photos - id }
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceVariant) {
        val unlock = if (card.closed) Modifier.clickable { choice.unlock(id) } else Modifier
        Column(Modifier.fillMaxWidth().then(unlock).padding(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Preview(card, false)
                Text(card.sheet.name, Modifier.weight(1f).padding(10.dp), style = MaterialTheme.typography.titleMedium)
                if (!choice.single) Checkbox(checked, pick, enabled = !card.closed)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (available || card.closed) "С фотографиями" else "Без фотографий", Modifier.weight(1f))
                Switch(photos, set, enabled = checked && available)
            }
        }
    }
}

@Composable
internal fun DrawerFolders(model: CatalogModel, modifier: Modifier, open: (Long?) -> Unit) {
    val page = model.directory
    var query by remember { mutableStateOf("") }
    Column(modifier.dismissSearch { query = "" }) {
        FormField(
            query,
            { query = it },
            placeholder = { Text("Поиск папок") },
            trailingIcon = { Voice { query = it } }
        )
        androidx.compose.foundation.layout.Spacer(Modifier.padding(top = 6.dp))
        if (query.isBlank()) {
            Tree(page.tree, Modifier.weight(1f), open = open)
        } else {
            LazyColumn(Modifier.weight(1f)) {
                items(page.tree.filter { it.name.contains(query.trim(), true) }, key = { it.id }) { node ->
                    Surface(onClick = { open(node.id) }, color = androidx.compose.ui.graphics.Color.Transparent) {
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FolderArt(node, false, page.locks.any { it.id == node.id })
                            Text(node.name, Modifier.padding(start = 8.dp))
                        }
                    }
                }
            }
        }
        Text(
            "Папок ${page.tree.size} · Таблиц ${page.totalSheets}",
            Modifier.padding(12.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
