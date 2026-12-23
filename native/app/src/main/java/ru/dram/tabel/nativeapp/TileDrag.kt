package ru.dram.tabel.nativeapp

import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.zIndex

internal class TileDrag {
    var active by mutableStateOf<Long?>(null)
    var shifts by mutableStateOf(emptyMap<Long, Offset>())
    var delta by mutableStateOf(Offset.Zero)
    var target: Long? = null
    private var pending by mutableStateOf(emptyList<Long>())
    val pendingSheets get() = pending.firstOrNull()?.let { it < 0 } == true

    fun commit(ids: List<Long>, model: CatalogModel) {
        if (model.busy) return
        pending = ids
        model.reorder(ids)
    }

    @Composable
    fun display(items: List<Item>, model: CatalogModel, folders: Layout, sheets: Layout): List<Item> {
        if (pending.isEmpty()) return items
        val order = if (pendingSheets) sheets.order else folders.order
        androidx.compose.runtime.LaunchedEffect(model.busy, order, pending) {
            if (!model.busy && (order == Order.Manual || model.failed)) pending = emptyList()
        }
        val byId = items.associateBy { it.id }
        val queue = pending.mapNotNull { byId[it] }.iterator()
        val keys = pending.toSet()
        return items.map { if (it.id in keys) queue.next() else it }
    }

    fun clear() {
        active = null
        target = null
        shifts = emptyMap()
        delta = Offset.Zero
    }

    fun move(id: Long, state: LazyGridState, amount: Offset) {
        val points = state.layoutInfo.visibleItemsInfo.sortedBy { it.index }.mapNotNull {
            val key = it.key as? Long ?: return@mapNotNull null
            key to Offset(it.offset.x + it.size.width / 2f, it.offset.y + it.size.height / 2f)
        }.toMap()
        val origin = points[id] ?: return
        val desired = origin + delta + amount
        val center = Offset(
            desired.x.coerceIn(points.values.minOf { it.x }, points.values.maxOf { it.x }),
            desired.y.coerceIn(points.values.minOf { it.y }, points.values.maxOf { it.y })
        )
        delta = center - origin
        val nearest = points.minBy { (center - it.value).getDistanceSquared() }.key
        if (target == nearest) return
        target = nearest
        val keys = points.keys.toMutableList()
        val index = keys.indexOf(nearest)
        keys.remove(id)
        keys.add(index, id)
        shifts = keys.zip(points.values).associate { (key, point) -> key to point - points.getValue(key) } - id
    }
}

@Composable
internal fun Modifier.dragTile(
    id: Long,
    ui: Browser,
    state: LazyGridState,
    drop: (Long) -> Unit
): Modifier {
    val drag = ui.drag
    val current by rememberUpdatedState(drop)
    val shift = if (drag.active == null) {
        Offset.Zero
    } else {
        animateOffsetAsState(drag.shifts[id] ?: Offset.Zero, label = "reorder").value
    }
    val active = drag.active == id
    return zIndex(if (active) 1f else 0f).graphicsLayer {
        val offset = if (active) drag.delta else shift
        translationX = offset.x
        translationY = offset.y
    }.pointerInput(id, state) {
        detectDragGesturesAfterLongPress(
            onDragStart = {
                drag.active = id
                ui.toggle(id)
            },
            onDragCancel = drag::clear,
            onDragEnd = {
                val target = drag.target
                if (target != null && target != id) {
                    ui.toggle(id)
                    state.requestScrollToItem(state.firstVisibleItemIndex, state.firstVisibleItemScrollOffset)
                    current(target)
                }
                drag.clear()
            }
        ) { change, amount ->
            change.consume()
            drag.move(id, state, amount)
        }
    }
}
