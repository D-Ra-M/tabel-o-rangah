package ru.dram.tabel.nativeapp

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex

internal fun drop(list: List<Item>, id: Long, delta: Offset, state: LazyGridState, model: CatalogModel) {
    val positions = state.layoutInfo.visibleItemsInfo.mapNotNull {
        val key = it.key as? Long ?: return@mapNotNull null
        key to Offset(it.offset.x + it.size.width / 2f, it.offset.y + it.size.height / 2f)
    }
    val origin = positions.firstOrNull { it.first == id }?.second ?: return
    val target = positions.minByOrNull { (origin + delta - it.second).getDistanceSquared() } ?: return
    reordered(list, id, target.first)?.let(model::reorder)
}

@Composable
internal fun Modifier.dragTile(id: Long, ui: Browser, movable: Boolean, drop: (Offset) -> Unit): Modifier {
    if (!movable) return this
    var delta by remember { mutableStateOf(Offset.Zero) }
    val current by rememberUpdatedState(drop)
    return zIndex(if (delta == Offset.Zero) 0f else 1f).graphicsLayer {
        translationX = delta.x
        translationY = delta.y
    }.pointerInput(id) {
        detectDragGesturesAfterLongPress(
            onDragStart = { ui.toggle(id) },
            onDragCancel = { delta = Offset.Zero },
            onDragEnd = {
                if (delta.getDistance() > viewConfiguration.touchSlop) {
                    current(delta)
                    ui.clear()
                }
                delta = Offset.Zero
            }
        ) { change, amount ->
            change.consume()
            delta += amount
        }
    }
}

internal fun Modifier.openSwipe(open: () -> Unit) = pointerInput(Unit) {
    var distance = 0f
    detectHorizontalDragGestures(
        onDragStart = { distance = 0f },
        onDragEnd = { if (distance > 56.dp.toPx()) open() }
    ) { change, dx ->
        distance += dx
        change.consume()
    }
}
