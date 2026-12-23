package ru.dram.tabel.nativeapp

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.edit
import ru.dram.tabel.nativeapp.ranking.POINT_LIMIT
import ru.dram.tabel.nativeapp.ranking.defaults

private object PointScroll : NestedScrollConnection {
    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity =
        Velocity(0f, available.y.coerceAtMost(0f))
}

private val labels = listOf("Оценка 5", "Оценка 4", "Оценка 3", "Оценка 2", "Оценка 1", "Опоздание (О)", "Не был (Н)")

@Composable
internal fun PointDialog(session: EditorSession?, cancel: () -> Unit, dismiss: () -> Unit, saved: () -> Unit) {
    val job = work()
    val prefs by job.context.catalog.data.collectAsState(initial = null)
    val common = prefs?.points() ?: return
    val initial = session?.points ?: common
    var inherit by remember { mutableStateOf(false) }
    var fields by remember { mutableStateOf(initial.map { it.toString() }) }
    val values = fields.mapNotNull { it.toIntOrNull()?.takeIf { n -> n in -POINT_LIMIT..POINT_LIMIT } }
    val valid = values.size == labels.size
    val close = { if (!job.busy) cancel() }
    SheetPanel(
        onDismissRequest = { if (!job.busy) dismiss() },
        title = { Text("Изменить баллы") },
        text = {
            val scroll = rememberScrollState()
            val scrolling = if (session == null) {
                Modifier.verticalScroll(scroll, enabled = scroll.maxValue > 0)
            } else {
                // Keep upward swipes in the form even when all fields fit in the sheet.
                Modifier.nestedScroll(PointScroll).verticalScroll(scroll, overscrollEffect = null)
            }
            Column(scrolling) {
                PointScope(session == null)
                Text(
                    "Целые числа от −9999 до 9999",
                    Modifier.padding(top = 6.dp, bottom = 4.dp),
                    style = MaterialTheme.typography.bodySmall
                )
                labels.forEachIndexed { i, label ->
                    PointField(label, fields[i], !job.busy) { next ->
                        inherit = false
                        fields = fields.toMutableList().apply { set(i, next) }
                    }
                }
                TextButton({
                    inherit = session != null
                    fields = (if (session == null) defaults else common).map { it.toString() }
                }, enabled = !job.busy) {
                    Text(if (session == null) "Вернуть стандартные баллы" else "Взять общие баллы")
                }
            }
        },
        back = { if (!job.busy) close() },
        dismissButton = { FormButton(dismiss, !job.busy, R.drawable.ic_close) { Text("Отмена") } },
        confirmButton = {
            FormButton({
                job.run("Не удалось сохранить баллы", {
                    job.context.catalog.edit { it.savePoints(session?.sheet?.id, values, inherit) }
                }) {
                    session?.updatePoints?.invoke(values)
                    saved()
                    job.toast("Баллы сохранены")
                }
            }, valid && !job.busy) { Text("Сохранить") }
        }
    )
}

@Composable
private fun PointField(label: String, raw: String, enabled: Boolean, change: (String) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            raw,
            {
                val digits = it.removePrefix("-")
                if (digits.all(Char::isDigit) && digits.length <= POINT_LIMIT.toString().length) change(it)
            },
            Modifier.weight(1f),
            enabled = enabled,
            label = { Text(label) },
            singleLine = true,
            isError = raw.toIntOrNull()?.let { it in -POINT_LIMIT..POINT_LIMIT } != true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
        )
        TextButton({
            change(if (raw.startsWith("-")) raw.drop(1) else "-$raw")
        }, enabled = enabled) { Text("±", style = MaterialTheme.typography.titleLarge) }
    }
}

@Composable
internal fun EditorPoints(session: EditorSession, ui: EditorUi) {
    if (ui.scoring) {
        PointDialog(session, {
            ui.scoring = false
            ui.menu = true
        }, { ui.scoring = false }) { ui.scoring = false }
    }
}

@Composable
private fun PointScope(common: Boolean) {
    val message = if (common) {
        "Изменения затрагивают все таблицы, кроме тех, где применены индивидуальные настройки."
    } else {
        "Изменения действительны только для текущей таблицы"
    }
    InfoCard(message)
}
