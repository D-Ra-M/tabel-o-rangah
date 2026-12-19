@file:Suppress("MagicNumber")

package ru.dram.tabel.nativeapp

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private fun quantity(n: Int, one: String, few: String, many: String): String {
    val word = when {
        n % 100 in 11..14 -> many
        n % 10 == 1 -> one
        n % 10 in 2..4 -> few
        else -> many
    }
    return "$n $word"
}

@Composable
internal fun Hero(page: Directory, ui: Browser) {
    val height = LocalConfiguration.current.screenHeightDp
    val term = ui.query.orEmpty().trim()
    if (height < 470 || ui.query != null) return
    val folders = page.folders.count { it.name.contains(term, true) }
    val tables = page.cards.count { it.sheet.name.contains(term, true) }
    val label = if (page.bin) {
        "Удаление через 30 дней · " + (folders + tables)
    } else {
        quantity(folders, "папка", "папки", "папок") + " · " + quantity(tables, "таблица", "таблицы", "таблиц")
    }
    Column(
        Modifier.fillMaxWidth().padding(top = (height * 0.06f).coerceIn(22f, 80f).dp, bottom = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            if (ui.selected.isEmpty()) page.title else "Выбрано: " + ui.selected.size,
            style = MaterialTheme.typography.headlineMedium,
            fontSize = 29.sp,
            textAlign = TextAlign.Center,
            maxLines = 2
        )
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
    }
}

@Composable
internal fun Header(model: CatalogModel, ui: Browser, back: Boolean, navigate: () -> Unit, menu: () -> Unit) {
    val page = model.directory
    Hero(page, ui)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = menu) { Glyph(R.drawable.ic_menu, "Меню") }
        if (LocalConfiguration.current.screenHeightDp < 470 && ui.query == null) {
            Text(page.title, Modifier.weight(1f), maxLines = 1)
        } else {
            Spacer(Modifier.weight(1f))
        }
        if (back) IconButton(onClick = navigate) { Glyph(R.drawable.ic_back, "Назад") }
        if (!page.bin) IconButton(onClick = { ui.name(true) }) { Glyph(R.drawable.ic_new_folder, "Создать папку") }
        IconButton(onClick = { ui.query = if (ui.query == null) "" else null }) {
            Glyph(R.drawable.ic_search, "Поиск")
        }
        Exchange(model, ui)
    }
    ui.query?.let {
        OutlinedTextField(
            it,
            { ui.query = it },
            Modifier.fillMaxWidth(),
            singleLine = true,
            shape = RoundedCornerShape(30.dp),
            trailingIcon = { Voice { ui.query = it } },
            placeholder = { Text("Поиск по названию") }
        )
    }
}

@Composable
internal fun CreateButton(model: CatalogModel, ui: Browser) {
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.End) {
        Button(
            { ui.name(false) },
            Modifier.height(55.dp),
            enabled = !model.busy,
            shape = RoundedCornerShape(23.dp)
        ) {
            Glyph(R.drawable.ic_edit, modifier = Modifier.padding(end = 9.dp))
            Text("Создать")
        }
    }
}
