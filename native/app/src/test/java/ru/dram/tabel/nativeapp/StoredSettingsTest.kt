package ru.dram.tabel.nativeapp

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.mutablePreferencesOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import ru.dram.tabel.nativeapp.ranking.defaults

class StoredSettingsTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun damagedFileFallsBackToDefaultsAndStaysWritable() = runBlocking {
        val file = folder.newFile("catalog.preferences_pb")
        file.writeBytes(ByteArray(64) { -1 })
        val store = PreferenceDataStoreFactory.create(corruptionHandler = defaultSettings) { file }
        assertEquals(defaults, store.data.first().points(1))
        val key = intPreferencesKey("ungroup")
        store.edit { it[key] = 1 }
        assertEquals(1, store.data.first()[key])
    }

    @Test
    fun settingsOfDeletedItemsAreRemoved() {
        val prefs = mutablePreferencesOf()
        prefs.savePoints(null, defaults.map { it + 1 })
        prefs.savePoints(1, defaults)
        prefs.savePoints(2, defaults)
        val kept = listOf("ungroup", "sorttrue", gridKey(true, null), gridKey(false, 3), gridKey(true, 3))
        (kept + gridKey(true, 4) + gridKey(false, 4)).forEach { prefs[intPreferencesKey(it)] = 1 }
        prefs.keepOnly(sheets = setOf(1), folders = setOf(3))
        val points = defaults.indices.flatMap { listOf(pointKey(null, it), pointKey(1, it)) }
        assertEquals((kept + points).toSet(), prefs.asMap().keys.map { it.name }.toSet())
    }
}
