@file:Suppress("MagicNumber")

package ru.dram.tabel.nativeapp

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

@Composable
internal fun Glyph(id: Int, modifier: Modifier = Modifier, label: String? = null) {
    Icon(painterResource(id), label, modifier)
}

@Composable
internal fun EmptyNotice(id: Int, label: String) {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxWidth().padding(top = 64.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Box(
            Modifier.size(80.dp).background(colors.primaryContainer, MaterialTheme.shapes.extraLarge),
            contentAlignment = Alignment.Center
        ) {
            Icon(painterResource(id), null, Modifier.size(40.dp), tint = colors.primary)
        }
        Text(label, color = colors.onSurfaceVariant, style = MaterialTheme.typography.titleMedium)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Suppress("LongParameterList")
@Composable
internal fun SheetPanel(
    onDismissRequest: () -> Unit,
    title: @Composable () -> Unit,
    confirmButton: @Composable () -> Unit,
    text: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null,
    top: Boolean = false,
    back: (() -> Unit)? = null,
    canHide: () -> Boolean = { true }
) {
    val body: @Composable () -> Unit = {
        NoticeLayer()
        PanelContents(onDismissRequest, {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (back != null) IconButton(back) { Glyph(R.drawable.ic_back, label = "Назад") }
                title()
            }
        }, confirmButton, text, dismissButton)
    }
    if (top) return TopPanel(onDismissRequest, body)
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetMaxWidth = 540.dp,
        sheetState = rememberModalBottomSheetState(
            skipPartiallyExpanded = true,
            confirmValueChange = { it != androidx.compose.material3.SheetValue.Hidden || canHide() }
        ),
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        body()
    }
}

@Composable
private fun PanelContents(
    onDismissRequest: () -> Unit,
    title: @Composable () -> Unit,
    confirmButton: @Composable () -> Unit,
    text: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)?
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(bottom = 20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).padding(start = 10.dp)) {
                androidx.compose.material3.ProvideTextStyle(MaterialTheme.typography.titleLarge, title)
            }
            IconButton(onDismissRequest) { Glyph(R.drawable.ic_close, label = "Закрыть") }
        }
        Box(Modifier.weight(1f, fill = false).padding(vertical = 10.dp)) { text() }
        if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.15f && dismissButton != null) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                confirmButton()
                dismissButton()
            }
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (dismissButton != null) {
                    Box(Modifier.weight(1f)) { dismissButton() }
                }
                Box(Modifier.weight(1f)) { confirmButton() }
            }
        }
    }
}

@Composable
internal fun MenuLine(icon: Int, label: String, enabled: Boolean = true, click: () -> Unit) {
    val presses = remember { MutableInteractionSource() }
    TextButton(
        onClick = click,
        interactionSource = presses,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).pressFeedback(presses),
        shape = MaterialTheme.shapes.medium
    ) {
        Glyph(icon, modifier = Modifier.padding(end = 14.dp))
        Text(
            label,
            Modifier.weight(1f),
            textAlign = TextAlign.Start,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.38f)
        )
    }
}
