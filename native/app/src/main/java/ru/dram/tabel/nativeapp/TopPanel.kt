package ru.dram.tabel.nativeapp

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch

@Composable
internal fun TopPanel(close: () -> Unit, body: @Composable () -> Unit) {
    val progress = remember { Animatable(-1f) }
    val scope = rememberCoroutineScope()
    val dismiss = rememberUpdatedState(close)
    Dialog(close, DialogProperties(usePlatformDefaultWidth = false)) {
        LaunchedEffect(Unit) { progress.animateTo(0f) }
        Box(Modifier.fillMaxSize().safeDrawingPadding().imePadding()) {
            Surface(
                Modifier.fillMaxWidth().graphicsLayer { translationY = size.height * progress.value }
                    .pointerInput(Unit) {
                        var offset = 0f
                        detectVerticalDragGestures(
                            onDragStart = { offset = 0f },
                            onDragCancel = { scope.launch { progress.animateTo(0f) } },
                            onDragEnd = {
                                scope.launch {
                                    if (offset < -52.dp.toPx()) {
                                        progress.animateTo(-1f)
                                        dismiss.value()
                                    } else {
                                        progress.animateTo(0f)
                                    }
                                }
                            }
                        ) { change, dy ->
                            change.consume()
                            offset = (offset + dy).coerceAtMost(0f)
                            scope.launch { progress.snapTo(offset / size.height.coerceAtLeast(1)) }
                        }
                    },
                shape = RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp),
                color = MaterialTheme.colorScheme.surface
            ) { Box(Modifier.padding(top = 12.dp)) { body() } }
        }
    }
}
