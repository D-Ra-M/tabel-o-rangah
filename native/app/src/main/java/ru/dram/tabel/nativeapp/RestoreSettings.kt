package ru.dram.tabel.nativeapp

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.room.withTransaction
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import ru.dram.tabel.nativeapp.storage.PendingSetting
import ru.dram.tabel.nativeapp.storage.TabelDatabase
import java.io.IOException

private val applying = Mutex()
private const val THEME = "archiveTheme"

internal fun TabelDatabase.stageSettings(values: Map<String, Int>, theme: Appearance? = null) {
    val rows = values.map { PendingSetting(it.key, it.value.toString()) }.toMutableList()
    if (theme != null) rows.add(PendingSetting(THEME, theme.name))
    if (rows.isNotEmpty()) {
        check(pendingSettings().list().isEmpty())
        pendingSettings().stage(rows)
    }
}

internal suspend fun TabelDatabase.finishSettings(context: Context) = applying.withLock {
    val rows = withTransaction { pendingSettings().list() }
    if (rows.isNotEmpty()) {
        val theme = rows.firstOrNull { it.name == THEME }
        context.catalog.edit { prefs ->
            if (theme != null) prefs.clearPoints()
            rows.filterNot { it.name == THEME }.forEach { prefs[intPreferencesKey(it.name)] = it.value.toInt() }
        }
        if (theme != null) context.settings.edit { it[themeKey] = theme.value }
        withTransaction { pendingSettings().clear() }
    }
}

/** Runs under the same lock as [finishSettings], so points of a table being imported are not removed. */
internal suspend fun TabelDatabase.pruneSettings(context: Context) = applying.withLock {
    val (sheets, folders) = withTransaction {
        versions().sheets().map { it.id }.toSet() to catalogRows().tree().map { it.id }.toSet()
    }
    try {
        context.catalog.edit { it.keepOnly(sheets, folders) }
    } catch (_: IOException) {
        // Unused values do no harm. The next start removes them.
    }
}
