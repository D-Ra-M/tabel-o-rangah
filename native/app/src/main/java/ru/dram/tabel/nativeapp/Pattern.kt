@file:Suppress("MagicNumber")

package ru.dram.tabel.nativeapp

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

private fun center(index: Int, cell: Float) = Offset((index % 3 + .5f) * cell, (index / 3 + .5f) * cell)

@Composable
internal fun PatternPad(form: Credentials, submit: () -> Unit) {
    var path by remember { mutableStateOf("") }
    val repeat = form.setup && form.input.isNotEmpty()
    val colors = MaterialTheme.colorScheme
    if (!form.full) InfoCard(if (repeat) "Повторите ключ" else "Соедините минимум 4 точки")
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Canvas(
            Modifier.size(216.dp).patternActions(form, submit).pointerInput(form) {
                val cell = size.width / 3f
                awaitEachGesture {
                    var point = awaitFirstDown()
                    path = ""
                    while (point.pressed) {
                        point.consume()
                        val hit = (0..8).find { (center(it, cell) - point.position).getDistance() < cell * .38f }
                        if (hit != null && ('1' + hit) !in path) path += ('1' + hit)
                        val id = point.id
                        point = awaitPointerEvent().changes.firstOrNull { it.id == id } ?: break
                    }
                    if (!form.busy) form.draw(path, submit)
                    path = ""
                }
            }
        ) {
            val cell = size.width / 3f
            path.zipWithNext { a, b ->
                drawLine(colors.primary, center(a - '1', cell), center(b - '1', cell), 3.dp.toPx())
            }
            repeat(9) {
                val active = ('1' + it) in path
                drawCircle(if (active) colors.primary else colors.outline, 8.dp.toPx(), center(it, cell))
            }
        }
    }
    if (repeat) MenuLine(R.drawable.ic_restore, "Начать заново", !form.busy) { form.reset(form.kind) }
}

private fun Credentials.draw(path: String, submit: () -> Unit) {
    error = ""
    if (setup && input.isNotEmpty()) {
        repeat = path
        if (input != path) error = "Ключи не совпадают"
    } else {
        input = path
        if (!kind.valid(input)) {
            input = ""
            error = "Соедините минимум 4 точки"
        } else if (auto) {
            submit()
        }
    }
}

private fun Modifier.patternActions(form: Credentials, submit: () -> Unit) = composed {
    var selected by remember(form.input, form.repeat) { mutableStateOf("") }
    semantics {
        contentDescription = "Графический ключ. Точки слева направо по рядам. Выбрано: " + selected.length
        customActions = (1..9).map { number ->
            CustomAccessibilityAction("Добавить точку $number") {
                if (!form.busy && number.toString() !in selected) selected += number
                true
            }
        } + listOf(
            CustomAccessibilityAction("Очистить") {
                selected = ""
                true
            },
            CustomAccessibilityAction("Закончить ввод") {
                if (!form.busy) form.draw(selected, submit)
                selected = ""
                true
            }
        )
    }
}
