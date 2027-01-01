package ru.dram.tabel.nativeapp

import android.app.Application
import android.database.sqlite.SQLiteException
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import ru.dram.tabel.nativeapp.ranking.MAX_COUNT
import ru.dram.tabel.nativeapp.ranking.Mark
import ru.dram.tabel.nativeapp.storage.Counts
import ru.dram.tabel.nativeapp.storage.Example
import ru.dram.tabel.nativeapp.storage.GradeStore
import ru.dram.tabel.nativeapp.storage.Library
import ru.dram.tabel.nativeapp.storage.TabelDatabase

enum class SaveStatus { Loading, Saving, Saved, Failed }

class RatingModel(application: Application) : AndroidViewModel(application) {
    private val database = TabelDatabase.get(application)
    private val store = GradeStore(database)
    private var confirmed: Example? = null
    var counts by mutableStateOf(Counts())
        private set
    var status by mutableStateOf(SaveStatus.Loading)
        private set
    var peers by mutableStateOf(emptyList<Pair<String, Counts>>())
        private set

    init {
        accessStorage {
            Library(database).cleanup()
            load()
        }
    }

    private fun accessStorage(action: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                action()
                status = SaveStatus.Saved
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: SQLiteException) {
                status = SaveStatus.Failed
            } catch (_: IllegalStateException) {
                status = SaveStatus.Failed
            }
        }
    }

    private suspend fun load() {
        val example = store.openExample()
        if (confirmed == null) counts = example.player.counts
        confirmed = example
        peers = example.peers
    }

    fun add(mark: Mark) {
        if (counts.values()[mark.ordinal] < MAX_COUNT) edit(counts.increment(mark))
    }

    fun reset() = edit(Counts())

    fun retry() = persist(reload = true)

    private fun edit(next: Counts) {
        counts = next
        if (status == SaveStatus.Saved) persist(reload = false)
    }

    // Only one writer. Taps during a transaction accumulate in the next snapshot.
    private fun persist(reload: Boolean) {
        status = SaveStatus.Saving
        accessStorage {
            if (reload) load()
            var current = checkNotNull(confirmed)
            while (counts != current.player.counts) {
                current = current.copy(player = store.save(current.player, counts))
                confirmed = current
            }
        }
    }
}
