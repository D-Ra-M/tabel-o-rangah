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
import ru.dram.tabel.nativeapp.storage.Entry
import ru.dram.tabel.nativeapp.storage.Folder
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
    val editor: EditorSession? = null,
    val locks: List<Folder> = emptyList(),
    val activity: Map<Long, Long> = emptyMap(),
) {
    val title get() = if (bin) "Корзина" else sheet?.name ?: folder?.name ?: "Главная"
}

internal class CatalogModel(application: Application) : AndroidViewModel(application) {
    // Created only after AccessModel has opened the vault.
    private val db = TabelDatabase.get(application)
    private val library = Library(db)
    private val dao = db.library()
    private val index = db.catalogRows()
    val gate = FolderGate(this)
    val display = Display(application)
    private val scroll = mutableMapOf<Long, EditorScroll>()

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
            collectPhotos(application, db)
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
        val locked = db.locks().ids().toSet()
        val closed = locked - gate.grants
        val hidden = hiddenFolders(all, closed)
        require(parent !in closed && parent !in hidden)
        val visible = all.filter { it.id !in hidden }
        val tree = visible.filter { it.deletedAt == null }
        val folders = if (bin) visible.filter { it.deletedAt != null } else tree.filter { it.parentId == parent }
        val sheets = if (bin) {
            index.bin().filter { it.folderId !in hidden && it.folderId !in closed }
        } else {
            dao.sheets(parent).filter { it.demoKey == null }
        }
        val cards = sheets.map { CardData(it, index.leaders(it.id), index.size(it.id)) }
        return Directory(
            parent?.let { dao.folder(it) },
            null,
            folders,
            cards,
            tree,
            totals(tree, index.parents()),
            bin,
            locks = all.filter { it.id in locked },
            activity = index.activity().filter { it.folderId !in hidden && it.folderId !in closed }
                .associate { it.folderId to it.latest }
        )
    }

    fun open(parent: Long?, bin: Boolean = false) = runTask {
        val locked = directory.locks.find { it.id == parent && it.id !in gate.grants }
        if (locked != null) {
            gate.request = Challenge(locked, GateAction.Open)
        } else {
            directory = db.withTransaction { read(parent, bin) }
        }
    }

    fun reset() {
        directory = Directory()
        options = false
        open(null)
    }

    fun change(ids: Set<Long>, command: Operation, target: Long? = null, name: String? = null) = runTask {
        val selection = Selection(ids.filter { it > 0 }.toSet(), ids.filter { it < 0 }.map { -it }.toSet())
        directory = db.withTransaction {
            val closed = directory.locks.map { it.id }.toSet() - gate.grants
            val blocked = hiddenFolders(index.tree(), closed) + closed
            require(target !in blocked && ids.none { it in blocked })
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
        if (command == Operation.Erase) collectPhotos(getApplication(), db)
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
        setting("sort${ids.first() > 0}", Order.Manual.ordinal)
    }

    fun show(sheet: Sheet) = runTask {
        val editor = EditorSession(getApplication(), db, sheet, viewModelScope)
        editor.scroll = scroll.getOrPut(sheet.id) { EditorScroll() }
        editor.load()
        directory = Directory(directory.folder, sheet, editor = editor, locks = directory.locks)
    }

    fun saveName(name: String, folder: Boolean, id: Long?, color: Int) = runTask {
        val parent = directory.folder?.id
        directory = db.withTransaction {
            when {
                folder && id == null -> {
                    val first = directory.folders.minOfOrNull { it.position } ?: 1L
                    dao.add(Folder(name, parent, color, position = first - 1))
                }
                id == null -> {
                    val first = directory.cards.minOfOrNull { it.sheet.position } ?: 1L
                    val created = library.createSheet(name, parent)
                    dao.update(checkNotNull(dao.sheet(created)).copy(position = first - 1))
                }
                folder -> dao.update(checkNotNull(dao.folder(id)).copy(name = name, color = color))
                else -> dao.update(checkNotNull(dao.sheet(id)).copy(name = name))
            }
            read(parent)
        }
    }
}
