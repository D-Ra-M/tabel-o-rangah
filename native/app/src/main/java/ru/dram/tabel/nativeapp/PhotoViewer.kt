package ru.dram.tabel.nativeapp

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

private const val CARD_HEIGHT = 0.72f
internal const val CLOSE_SCRIM_ALPHA = 0.65f
private const val MAX_ZOOM = 5f

@Composable
internal fun PhotoViewer(
    session: EditorSession,
    file: String,
    replace: () -> Unit,
    remove: () -> Unit,
    close: () -> Unit
) {
    var loading by remember(file) { mutableStateOf(true) }
    val photo by produceState<ImageBitmap?>(null, file) {
        value = session.thumbnails.load(file, PORTRAIT_EDGE, full = true)?.asImageBitmap()
        loading = false
    }
    Dialog(close, DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.safeDrawingPadding().padding(16.dp).widthIn(max = 520.dp)
                .fillMaxWidth().fillMaxHeight(CARD_HEIGHT),
            shape = MaterialTheme.shapes.extraLarge,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column {
                val frame = Modifier.weight(1f).fillMaxWidth().clipToBounds().background(Color.Black)
                Box(frame, contentAlignment = Alignment.Center) {
                    val image = photo
                    when {
                        image != null -> ZoomPhoto(image)
                        loading -> CircularProgressIndicator()
                        else -> Text("Не удалось открыть фото", color = Color.White)
                    }
                    ClosePhoto(close, Modifier.align(Alignment.TopEnd))
                }
                Row(Modifier.fillMaxWidth().padding(6.dp)) {
                    TextButton(replace, Modifier.weight(1f)) { Text("Заменить фото") }
                    TextButton(remove, Modifier.weight(1f)) {
                        Text("Убрать фото", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}

@Composable
private fun ZoomPhoto(image: ImageBitmap) {
    var size by remember { mutableStateOf(IntSize.Zero) }
    var scale by remember(size) { mutableFloatStateOf(1f) }
    var offset by remember(size) { mutableStateOf(Offset.Zero) }
    val gestures = rememberTransformableState { zoom, pan, _ ->
        scale = (scale * zoom).coerceIn(1f, MAX_ZOOM)
        val fit = minOf(size.width.toFloat() / image.width, size.height.toFloat() / image.height)
        val x = ((image.width * fit * scale - size.width) / 2).coerceAtLeast(0f)
        val y = ((image.height * fit * scale - size.height) / 2).coerceAtLeast(0f)
        offset = Offset((offset.x + pan.x).coerceIn(-x, x), (offset.y + pan.y).coerceIn(-y, y))
    }
    Image(
        image,
        "Фотография",
        Modifier.fillMaxSize().onSizeChanged { size = it }.transformable(gestures).graphicsLayer {
            scaleX = scale
            scaleY = scale
            translationX = offset.x
            translationY = offset.y
        }
    )
}

@Composable
private fun ClosePhoto(close: () -> Unit, modifier: Modifier) {
    IconButton(
        onClick = close,
        modifier = modifier.padding(8.dp).size(48.dp)
            .background(Color.Black.copy(alpha = CLOSE_SCRIM_ALPHA), CircleShape)
    ) {
        androidx.compose.material3.Icon(
            androidx.compose.ui.res.painterResource(R.drawable.ic_close),
            "Закрыть фото",
            tint = Color.White
        )
    }
}
