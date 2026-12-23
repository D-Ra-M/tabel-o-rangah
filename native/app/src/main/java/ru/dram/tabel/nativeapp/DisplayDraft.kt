package ru.dram.tabel.nativeapp

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.intPreferencesKey

internal class DisplayDraft(initial: Preferences) {
    var prefs by mutableStateOf(initial)
        private set
    val changes = mutableMapOf<String, Int>()

    fun setting(key: String, value: Int) {
        changes[key] = value
        prefs = prefs.toMutablePreferences().apply { set(intPreferencesKey(key), value) }
    }
}

@Composable
internal fun DisplayTabs(draft: DisplayDraft, key: String) {
    Row(
        Modifier.fillMaxWidth().padding(bottom = 12.dp)
            .background(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.large).padding(4.dp)
    ) {
        listOf("Таблицы", "Папки").forEachIndexed { index, label ->
            val colors = MaterialTheme.colorScheme
            val active = draft.prefs.value(key) == index
            Surface(
                selected = active,
                onClick = { draft.setting(key, index) },
                modifier = Modifier.weight(1f),
                shape = MaterialTheme.shapes.large,
                color = if (active) MaterialTheme.colorScheme.surface else Color.Transparent
            ) {
                Text(
                    label,
                    Modifier.padding(vertical = 14.dp),
                    color = if (active) colors.primary else colors.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    style = MaterialTheme.typography.titleMedium
                )
            }
        }
    }
}
