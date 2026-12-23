package ru.dram.tabel.nativeapp

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import ru.dram.tabel.nativeapp.ranking.defaults
import ru.dram.tabel.nativeapp.storage.Entry
import ru.dram.tabel.nativeapp.storage.Grades
import ru.dram.tabel.nativeapp.storage.Sheet

internal class TableChoice(cards: List<CardData>, preset: Boolean, val available: Set<Long>? = null) {
    val single = preset && cards.size == 1 && available == null
    var cards by mutableStateOf(cards)
    var unlock: (Long) -> Unit = {}
    val all get() = this.cards.filterNot { it.closed }.map { it.sheet.id }.toSet()
    var picked by mutableStateOf(if (preset) all else emptySet())
    var photos by mutableStateOf(available.orEmpty())
}

@Composable
internal fun TableList(choice: TableChoice, modifier: Modifier = Modifier) {
    val all = choice.all
    val available = choice.available ?: all
    LazyColumn(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (all.size > 1) {
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        val partial = choice.photos.isNotEmpty() && choice.photos != available
                        val label = if (partial) {
                            "С фотографиями · ${choice.photos.size} из ${available.size}"
                        } else {
                            "С фотографиями"
                        }
                        Text(label, Modifier.weight(1f, fill = false).padding(end = 8.dp))
                        Switch(
                            available.isNotEmpty() && choice.photos == available,
                            { choice.photos = if (it) available else emptySet() },
                            enabled = available.isNotEmpty()
                        )
                    }
                    TriStateCheckbox(
                        when (choice.picked) {
                            all -> ToggleableState.On
                            emptySet<Long>() -> ToggleableState.Off
                            else -> ToggleableState.Indeterminate
                        },
                        { choice.picked = if (choice.picked == all) emptySet() else all },
                        Modifier.semantics { contentDescription = "Выбрать все таблицы" }
                    )
                }
            }
        }
        items(choice.cards, key = { it.sheet.id }) { card ->
            ShareCard(card, choice, card.sheet.id in available)
        }
    }
}

private const val ROWS_SHOWN = 3

internal fun importChoice(groups: List<Group>, points: List<Int> = defaults): TableChoice {
    val cards = groups.mapIndexed { index, group ->
        val rows = group.people.take(ROWS_SHOWN).map { Entry(it.name, Grades(0, it.counts)) }
        CardData(Sheet(group.title, id = index.toLong()), rows, group.people.size, group.weights ?: points)
    }
    val images = groups.indices.filter { groups[it].images.isNotEmpty() }.map { it.toLong() }.toSet()
    return TableChoice(cards, true, images)
}

internal fun TableChoice.chosen(groups: List<Group>) = picked.sorted().map {
    val group = groups[it.toInt()]
    if (it in photos) group else group.copy(images = emptyMap())
}

@Composable
internal fun Selection(job: Work, model: CatalogModel, groups: List<Group>, close: () -> Unit, previous: () -> Unit) {
    val page = model.directory
    val prefs by job.context.catalog.data.collectAsState(initial = null)
    val points = prefs?.points() ?: defaults
    val choice = remember(groups, points) { importChoice(groups, points) }
    var folder by remember { mutableStateOf(page.folder?.id) }
    var choosing by remember { mutableStateOf(false) }
    val back = { choosing = false }
    if (choosing) {
        SheetPanel(close, { Text("Куда загрузить") }, {
            FormButton(close, icon = R.drawable.ic_close) { Text("Отмена") }
        }, {
            Column {
                Action({
                    folder = null
                    back()
                }, Icons.Default.Home, secondary = true) {
                    Text("Главная", Modifier.weight(1f))
                    if (folder == null) Glyph(R.drawable.ic_check, label = "Выбрано")
                }
                Tree(page.tree, Modifier.weight(1f, fill = false), folder, model.gate) {
                    folder = it
                    back()
                }
            }
        }, back = back)
        return
    }
    fun submit() {
        val destination = folder
        val tables = choice.chosen(groups)
        job.run("Не удалось загрузить таблицы. Проверьте фотографии и свободное место.", {
            Importer(job.context, job.db).load(tables, destination)
        }) {
            model.open(destination)
            close()
        }
    }
    SheetPanel(
        onDismissRequest = { if (!job.busy) close() },
        back = { if (!job.busy) previous() },
        dismissButton = { FormButton(close, !job.busy, R.drawable.ic_close) { Text("Отмена") } },
        title = { Text("Загрузить · " + choice.picked.size) },
        text = {
            Column {
                val target = page.tree.find { it.id == folder }
                Row(
                    Modifier.fillMaxWidth().clickable(!job.busy) { choosing = true }.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (target == null) Glyph(R.drawable.ic_home) else FolderArt(target, false, false)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text("Куда загрузить", style = MaterialTheme.typography.labelMedium)
                        Text(target?.name ?: "Главная", style = MaterialTheme.typography.titleMedium)
                    }
                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Выбрать папку")
                }
                TableList(choice, Modifier.weight(1f, fill = false))
            }
        },
        confirmButton = {
            FormButton(::submit, choice.picked.isNotEmpty() && !job.busy, R.drawable.ic_import) { Text("Загрузить") }
        }
    )
}
