package ru.dram.tabel.nativeapp

import android.app.Application
import android.database.sqlite.SQLiteException
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import kotlinx.coroutines.launch
import ru.dram.tabel.nativeapp.storage.Counts
import ru.dram.tabel.nativeapp.storage.Entry
import ru.dram.tabel.nativeapp.storage.Folder
import ru.dram.tabel.nativeapp.storage.GradeStore
import ru.dram.tabel.nativeapp.storage.Library
import ru.dram.tabel.nativeapp.storage.Selection
import ru.dram.tabel.nativeapp.storage.Sheet
import ru.dram.tabel.nativeapp.storage.TabelDatabase

internal const val NAME_LIMIT = 60

internal data class CardData(val sheet: Sheet, val preview: List<Entry>, val size: Int)
internal data class Directory(
    val folder: Folder? = null,
    val sheet: Sheet? = null,
    val folders: List<Folder> = emptyList(),
    val cards: List<CardData> = emptyList(),
    val tree: List<Folder> = emptyList(),
    val totals: Map<Long, String> = emptyMap(),
    val bin: Boolean = false,
    val entries: List<Entry> = emptyList(),
) {
    val title get() = if (bin) "Корзина" else sheet?.name ?: folder?.name ?: "Главная"
}

internal class CatalogModel(application: Application) : AndroidViewModel(application) {
    // Created only after AccessModel has opened the vault.
    private val db = TabelDatabase.get(application)
    private val library = Library(db)
    private val dao = db.library()
    private val index = db.catalogRows()
    val display = Display(application)

    fun setting(key: String, value: Int) {
        viewModelScope.launch {
            try {
                display.set(key, value)
            } catch (_: java.io.IOException) {
                failed = true
            }
        }
    }
    var directory by mutableStateOf(Directory())
        private set
    var busy by mutableStateOf(false)
        private set
    var failed by mutableStateOf(false)
        private set
    var options by mutableStateOf(false)

    init {
        runTask {
            library.cleanup()
            directory = db.withTransaction { read(null) }
        }
    }

    private fun runTask(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        failed = false
        viewModelScope.launch {
            try {
                action()
            } catch (_: SQLiteException) {
                failed = true
            } catch (_: IllegalStateException) {
                failed = true
            } catch (_: IllegalArgumentException) {
                failed = true
            } finally {
                busy = false
            }
        }
    }

    private fun read(parent: Long?, bin: Boolean = false): Directory {
        val demo = db.rows().example()?.folderId
        val all = index.tree().filter { it.id != demo }
        val tree = all.filter { it.deletedAt == null }
        val folders = if (bin) all.filter { it.deletedAt != null } else tree.filter { it.parentId == parent }
        val sheets = if (bin) index.bin() else dao.sheets(parent).filter { it.demoKey == null }
        val cards = sheets.map { CardData(it, index.leaders(it.id), index.size(it.id)) }
        return Directory(parent?.let { dao.folder(it) }, null, folders, cards, tree, totals(tree, index.parents()), bin)
    }

    fun open(parent: Long?, bin: Boolean = false) = runTask {
        directory = db.withTransaction { read(parent, bin) }
    }

    fun change(ids: Set<Long>, command: Operation, target: Long? = null, name: String? = null) = runTask {
        val selection = Selection(ids.filter { it > 0 }.toSet(), ids.filter { it < 0 }.map { -it }.toSet())
        directory = db.withTransaction {
            when (command) {
                Operation.Move -> library.move(selection, name?.let { library.createFolder(it, target) } ?: target)
                Operation.Trash -> library.trash(selection)
                Operation.Restore -> library.restore(selection)
                Operation.Erase -> {
                    selection.sheets.chunked(SQL_BATCH).forEach { index.eraseSheets(it) }
                    selection.folders.chunked(SQL_BATCH).forEach { index.eraseFolders(it) }
                }
            }
            read(directory.folder?.id, directory.bin)
        }
    }

    fun reorder(ids: List<Long>) = runTask {
        directory = db.withTransaction {
            ids.forEachIndexed { order, id ->
                if (id > 0) {
                    dao.update(checkNotNull(dao.folder(id)).copy(position = order.toLong()))
                } else {
                    dao.update(checkNotNull(dao.sheet(-id)).copy(position = order.toLong()))
                }
            }
            read(directory.folder?.id)
        }
    }

    fun show(sheet: Sheet) = runTask {
        val rows = db.withTransaction {
            db.catalogRows().entries(sheet.id, -1).map { row ->
                val id = row.grades.participantId
                if (db.journal().pending(id) == null) row else row.copy(grades = GradeStore(db).recover(id))
            }
        }
        directory = Directory(directory.folder, sheet, entries = rows)
    }

    fun saveName(name: String, folder: Boolean, id: Long?, color: Int) = runTask {
        val parent = directory.folder?.id
        directory = db.withTransaction {
            when {
                folder && id == null -> dao.add(Folder(name, parent, color))
                id == null -> library.createSheet(name, parent)
                folder -> dao.update(checkNotNull(dao.folder(id)).copy(name = name, color = color))
                else -> dao.update(checkNotNull(dao.sheet(id)).copy(name = name))
            }
            read(parent)
        }
    }

    fun addRow(name: String) = runTask {
        val sheet = checkNotNull(directory.sheet)
        directory = db.withTransaction {
            library.addParticipant(sheet.id, name, directory.entries.size.toLong())
            directory.copy(entries = db.catalogRows().entries(sheet.id, -1))
        }
    }

    fun save(row: Entry, counts: Counts) = runTask {
        val saved = GradeStore(db).save(row.grades, counts)
        directory = directory.copy(
            entries = directory.entries.map {
                if (it.grades.participantId == saved.participantId) it.copy(grades = saved) else it
            }
        )
    }
}
