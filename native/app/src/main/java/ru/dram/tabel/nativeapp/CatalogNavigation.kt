package ru.dram.tabel.nativeapp

import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow

private const val BUTTON = 48
private const val TITLE_ROOM = 96
private const val MAIN_BUTTONS = 4
private const val FOLDER_BUTTONS = 6

internal fun compactNavigation(width: Int, fontScale: Float, back: Boolean): Boolean {
    val buttons = if (back) FOLDER_BUTTONS else MAIN_BUTTONS
    return width < buttons * BUTTON + TITLE_ROOM * fontScale.coerceAtLeast(1f)
}

@Composable
internal fun CatalogTitle(name: String, modifier: Modifier, large: Boolean) {
    var clipped by remember(name) { mutableStateOf(false) }
    var expanded by remember(name) { mutableStateOf(false) }
    val reveal = if (clipped) Modifier.clickable(onClickLabel = "Полное название") { expanded = true } else Modifier
    Text(
        name,
        modifier.then(reveal),
        maxLines = if (large) 2 else 1,
        style = if (large) MaterialTheme.typography.headlineLarge else MaterialTheme.typography.titleLarge,
        textAlign = if (large) TextAlign.Center else TextAlign.Start,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = { clipped = it.hasVisualOverflow }
    )
    if (expanded) {
        AlertDialog(
            onDismissRequest = { expanded = false },
            text = { Text(name, Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = { TextButton({ expanded = false }) { Text("Закрыть") } }
        )
    }
}

@Composable
internal fun NavigationActions(model: CatalogModel, ui: Browser, drawer: () -> Unit, close: () -> Unit) {
    if (ui.canGoBack(model.directory)) {
        MenuLine(R.drawable.ic_menu, "Меню") {
            close()
            drawer()
        }
    }
    if (model.directory.folder != null) {
        MenuLine(R.drawable.ic_home, "На главную") {
            close()
            model.open(null)
        }
    }
    if (!model.directory.bin) {
        MenuLine(R.drawable.ic_new_folder, "Создать папку") {
            close()
            ui.name(true)
        }
    }
}
