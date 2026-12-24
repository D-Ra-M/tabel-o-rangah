package ru.dram.tabel.nativeapp.security

import android.app.Application
import android.database.sqlite.SQLiteException
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.dram.tabel.nativeapp.Challenge
import ru.dram.tabel.nativeapp.GateAction
import ru.dram.tabel.nativeapp.UnseenCodes
import ru.dram.tabel.nativeapp.finishSettings
import ru.dram.tabel.nativeapp.storage.Folder
import ru.dram.tabel.nativeapp.storage.TabelDatabase
import java.io.IOException
import java.security.GeneralSecurityException

internal enum class Page { Home, Error }

internal class AccessModel(application: Application) : AndroidViewModel(application) {
    private val unseen = UnseenCodes()
    private val app = Folder("Блокировка приложения", id = 0)
    var request by mutableStateOf<Challenge?>(null)

    /** File opened from another app. Waits here until the user unlocks the app. */
    var incoming by mutableStateOf<Uri?>(null)

    var page by mutableStateOf(Page.Home)
        private set
    var lock by mutableStateOf(LockState(false))
        private set
    var busy by mutableStateOf(false)
        private set

    init {
        initialize()
    }

    fun initialize() = task {
        val db = withContext(Dispatchers.IO) {
            PrivateFiles(getApplication(), temporary = true).cleanup()
            TabelDatabase.get(getApplication())
        }
        db.finishSettings(getApplication())
        val protection = FolderProtection(db, 0, getApplication<Application>().uptime())
        lock = protection.state()
        request = if (lock.enabled) Challenge(app, GateAction.Resume) else null
        page = Page.Home
    }

    private fun task(block: suspend () -> Unit) {
        if (busy) return
        busy = true

        viewModelScope.launch {
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: GeneralSecurityException) {
                page = Page.Error
            } catch (_: IOException) {
                page = Page.Error
            } catch (_: SQLiteException) {
                page = Page.Error
            } catch (_: IllegalStateException) {
                page = Page.Error
            } finally {
                busy = false
            }
        }
    }

    fun background() {
        unseen.keep(request)
        request = if (lock.enabled || request != null) Challenge(app, GateAction.Resume) else null
    }

    fun manage() {
        request = Challenge(app, if (lock.enabled) GateAction.Manage else GateAction.Create)
    }

    fun finish(item: Challenge, state: LockState) {
        if (request !== item) return
        lock = state
        if (!unseen.show(item, state.enabled)) request = null
    }
}
