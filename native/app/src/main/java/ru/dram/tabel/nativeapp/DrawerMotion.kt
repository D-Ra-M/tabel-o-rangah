package ru.dram.tabel.nativeapp

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DrawerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.dp

@Composable
internal fun DrawerFocus(drawer: DrawerState, ui: Browser) {
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(drawer.isOpen) {
        if (drawer.isOpen) ui.query = null
        focus.clearFocus()
        keyboard?.hide()
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun Modifier.dismissSearch(close: () -> Unit): Modifier {
    val focus = LocalFocusManager.current
    val visible = WindowInsets.isImeVisible
    var previous by remember { mutableStateOf(false) }
    val dismiss by rememberUpdatedState(close)
    LaunchedEffect(visible) {
        if (previous && !visible) {
            focus.clearFocus()
            dismiss()
        }
        previous = visible
    }
    return pointerInput(focus) {
        detectTapGestures {
            focus.clearFocus()
            dismiss()
        }
    }
}

@Composable
internal fun DrawerFooter(model: CatalogModel, hide: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically) {
        Surface(
            onClick = {
                model.open(null, true)
                hide()
            },
            modifier = Modifier.weight(1f),
            shape = MaterialTheme.shapes.large,
            color = colors.surfaceVariant
        ) {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Glyph(R.drawable.ic_trash)
                Text("Корзина", Modifier.weight(1f).padding(start = 8.dp))
                Surface(shape = CircleShape, color = colors.primaryContainer) {
                    Text(model.directory.trashCount.toString(), Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
                }
            }
        }
        Surface(
            modifier = Modifier.padding(horizontal = 6.dp),
            shape = CircleShape,
            color = colors.surfaceVariant
        ) {
            PressIcon(onClick = {
                hide()
                model.options = true
            }) { Glyph(R.drawable.ic_settings, label = "Настройки") }
        }
    }
}
