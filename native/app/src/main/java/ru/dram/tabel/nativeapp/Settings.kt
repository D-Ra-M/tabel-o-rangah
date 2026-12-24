package ru.dram.tabel.nativeapp

import android.app.Application
import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.IOException

internal val Context.settings by preferencesDataStore("appearance", corruptionHandler = defaultSettings)
internal val themeKey = stringPreferencesKey("theme")

data class ThemeState(val appearance: Appearance = Appearance.System, val failed: Boolean = false)

class Settings(application: Application) : AndroidViewModel(application) {
    private val store = application.settings
    private val writeFailed = MutableStateFlow(false)

    val state = store.data.map { ThemeState(Appearance.read(it[themeKey])) }
        .catch {
            if (it !is IOException) throw it
            emit(ThemeState(failed = true))
        }
        .combine(writeFailed) { current, failed -> current.copy(failed = current.failed || failed) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, ThemeState())

    fun choose(appearance: Appearance) {
        viewModelScope.launch {
            try {
                store.edit { it[themeKey] = appearance.name }
                writeFailed.value = false
            } catch (_: IOException) {
                writeFailed.value = true
            }
        }
    }
}
