package ru.dram.tabel.nativeapp.security

import android.app.Application
import android.database.sqlite.SQLiteException
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.dram.tabel.nativeapp.storage.GradeStore
import ru.dram.tabel.nativeapp.storage.TabelDatabase
import java.io.IOException
import java.security.GeneralSecurityException

internal enum class Page { Home, Unlock, Setup, Remove, Recovery, Code, Table, Error }

internal class AccessModel(application: Application) : AndroidViewModel(application) {
    private lateinit var protection: FolderProtection
    var page by mutableStateOf(Page.Home)
        private set
    var lock by mutableStateOf(LockState(false))
        private set
    var busy by mutableStateOf(false)
        private set
    var message by mutableStateOf("")
        private set
    var code by mutableStateOf("")
        private set
    val protectedScreen get() = page != Page.Home && (lock.enabled || page != Page.Table)
    private var epoch = 0

    init {
        initialize()
    }

    fun initialize() = task {
        val db = withContext(Dispatchers.IO) {
            PrivateFiles(getApplication(), temporary = true).cleanup()
            TabelDatabase.get(getApplication())
        }
        protection = FolderProtection(db, GradeStore(db).exampleFolder())
        lock = protection.state()
        page = Page.Home
    }

    private fun task(block: suspend (Int) -> Unit) {
        if (busy) return
        busy = true
        message = ""
        viewModelScope.launch {
            try {
                block(epoch)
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

    fun home() {
        epoch++
        code = ""
        message = ""
        if (page != Page.Error) page = Page.Home
    }

    fun onBackground() {
        if (lock.enabled || page != Page.Table) home()
    }

    fun open() {
        if (!busy && page == Page.Home) page = if (lock.enabled) Page.Unlock else Page.Table
    }

    fun manage() {
        if (!busy && page == Page.Home) page = if (lock.enabled) Page.Remove else Page.Setup
    }

    fun recover() {
        if (!busy && lock.enabled) page = Page.Recovery
    }

    fun enable(password: String, biometric: Boolean) = task { ticket ->
        val generated = protection.enable(password, biometric)
        lock = protection.state()
        if (ticket == epoch) {
            code = generated
            page = Page.Code
        }
    }

    fun submit(input: String) = task { ticket ->
        val action = page
        val remove = action == Page.Remove || action == Page.Recovery
        val result = protection.verify(input, remove, action == Page.Recovery)
        lock = protection.state()
        if (ticket == epoch) {
            when (result) {
                Verdict.Granted -> page = if (remove) Page.Home else Page.Table
                Verdict.Delayed -> message = "Слишком много попыток. Повторите через 30 секунд."
                Verdict.Denied -> message = "Проверьте пароль или код восстановления."
            }
        }
    }

    fun biometricResult(): (Boolean) -> Unit {
        val ticket = epoch
        return { success ->
            val current = ticket == epoch && page == Page.Unlock
            if (current && lock.alias != null && !busy) {
                if (success) page = Page.Table else message = "Вход отменён. Можно ввести пароль."
            }
        }
    }
}
