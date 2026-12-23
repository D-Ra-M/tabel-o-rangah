package ru.dram.tabel.nativeapp

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.layout.layout
import kotlin.math.roundToInt

internal class TitleScroll(private val quickReturn: Boolean = false) : NestedScrollConnection {
    private var height by mutableFloatStateOf(0f)
    private var hidden by mutableFloatStateOf(0f)
    val collapsed get() = height > 0 && hidden >= height

    private fun move(dy: Float): Offset {
        val before = hidden
        hidden = (hidden - dy).coerceIn(0f, height)
        return Offset(0f, before - hidden)
    }

    override fun onPreScroll(available: Offset, source: NestedScrollSource) =
        move(if (quickReturn) available.y else available.y.coerceAtMost(0f))

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource) =
        if (quickReturn) Offset.Zero else move(available.y.coerceAtLeast(0f))

    @Composable
    fun Title(content: @Composable () -> Unit) {
        Box(
            Modifier.clipToBounds().layout { measurable, constraints ->
                val child = measurable.measure(constraints)
                height = child.height.toFloat()
                val offset = hidden.roundToInt().coerceAtMost(child.height)
                layout(child.width, child.height - offset) {
                    child.placeRelative(0, -offset)
                }
            }
        ) { content() }
    }
}
