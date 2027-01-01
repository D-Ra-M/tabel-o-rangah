package ru.dram.tabel.nativeapp

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp

internal fun actionsFit(width: Int, gap: Int, first: Int, second: Int): Boolean =
    maxOf(first, second) <= (width - gap) / 2

@Composable
internal fun DialogActions(confirm: (@Composable () -> Unit)?, dismiss: (@Composable () -> Unit)?) {
    if (confirm == null || dismiss == null) {
        (confirm ?: dismiss)?.invoke()
        return
    }
    Layout(
        content = {
            Box { dismiss() }
            Box { confirm() }
        },
        modifier = Modifier
    ) { children, constraints ->
        val gap = 6.dp.roundToPx()
        val width = constraints.maxWidth
        val (cancel, submit) = children
        val horizontal = actionsFit(
            width,
            gap,
            cancel.maxIntrinsicWidth(Constraints.Infinity),
            submit.maxIntrinsicWidth(Constraints.Infinity)
        )
        val buttonWidth = if (horizontal) (width - gap) / 2 else width
        val bounds = constraints.copy(minWidth = buttonWidth, maxWidth = buttonWidth, minHeight = 0)
        val left = cancel.measure(bounds)
        val right = submit.measure(bounds)
        val height = if (horizontal) maxOf(left.height, right.height) else right.height + gap + left.height
        layout(width, height) {
            left.placeRelative(0, if (horizontal) 0 else right.height + gap)
            right.placeRelative(width - buttonWidth, 0)
        }
    }
}
