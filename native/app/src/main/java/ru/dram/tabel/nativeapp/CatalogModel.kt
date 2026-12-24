package ru.dram.tabel.nativeapp

import android.app.Application
import android.database.sqlite.SQLiteException
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import ru.dram.tabel.nativeapp.ranking.defaults
import ru.dram.tabel.nativeapp.storage.Entry
import ru.dram.tabel.nativeapp.storage.Folder
import ru.dram.tabel.nativeapp.storage.Library
import ru.dram.tabel.nativeapp.storage.Selection
import ru.dram.tabel.nativeapp.storage.Sheet
import ru.dram.tabel.nativeapp.storage.TabelDatabase
import java.io.IOException

internal const val NAME_LIMIT = 60

internal data class CardData(
    val sheet: Sheet,
    val preview: List<Entry>,
    val size: Int,
    val points: List<Int> = defaults,
    val closed: Boolean = false
)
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
    val totalSheets: Int = 0,
    val trashCount: Int = 0,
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

    fun applyDisplay(changes: Map<String, Int>) {
        viewModelScope.launch {
            try {
                display.applyChanges(changes)
            } catch (_: IOException) {
                failed = true
            }
        }
    }
    var directory by mutableStateOf(Directory())
        private set
    var busy by mutableStateOf(false)
        private set
    var lockedSelection by mutableStateOf(false)
        private set
    var failed by mutableStateOf(false)
        private set
    var options by mutableStateOf(false)
    var incoming by mutableStateOf<Uri?>(null)

    init {
        runTask {
            library.cleanup()
            collectPhotos(application, db)
            db.pruneSettings(application)
            directory = db.withTransaction { read(null) }
        }
    }

    private fun runTask(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        failed = false
        lockedSelection = false
        viewModelScope.launch {
            try {
                action()
            } catch (_: LockedSelectionException) {
                lockedSelection = true
                failed = true
            } catch (_: SQLiteException) {
                failed = true
            } catch (_: IOException) {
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

    private suspend fun read(parent: Long?, bin: Boolean = false): Directory {
        val demo = db.rows().example()?.folderId
        val all = index.tree().filter { it.id != demo }
        db.locks().cleanExtra()
        val locked = db.locks().ids().toSet()
        val closed = locked - gate.grants
        val hidden = hiddenFolders(all, closed)
        require(parent !in closed && parent !in hidden)
        val visible = all.filter { it.id !in hidden }
        val tree = activeTree(visible, closed)
        require(parent == null || tree.any { it.id == parent })
        val folders = if (bin) visible.filter { it.deletedAt != null } else tree.filter { it.parentId == parent }
        val sheets = if (bin) {
            index.bin().filter { it.folderId !in hidden && it.folderId !in closed }
        } else {
            dao.sheets(parent).filter { it.demoKey == null }
        }
        val cards = index.cards(sheets, display.values.first(), closed)
        return Directory(
            parent?.let { dao.folder(it) },
            null,
            folders,
            cards,
            tree,
            totals(tree, index.parents().filterNot { it in closed }),
            bin,
            totalSheets = visibleSheets(db.versions().sheets(), tree, closed).size,
            trashCount = visible.count { it.deletedAt != null } +
                index.bin().count { it.folderId !in hidden && it.folderId !in closed },
            locks = all.filter { it.id in locked } + locked.filter { it < 0 }.mapNotNull { key ->
                dao.sheet(-key)?.let { Folder(it.name, id = key) }
            },
            activity = db.editor().activity().filter { it.folderId !in hidden && it.folderId !in closed }
                .associate { it.folderId to it.latest }
        )
    }

    suspend fun search(page: Directory, query: String): Directory = db.withTransaction {
        val closed = page.locks.map { it.id }.toSet() - gate.grants
        val results = visibleSheets(db.versions().sheets(), page.tree, closed).filter { it.name.contains(query, true) }
        page.copy(
            folders = page.tree.filter { it.name.contains(query, true) },
            cards = index.cards(results, display.values.first(), closed)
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
            val closed = db.locks().ids().toSet() - gate.grants
            if (closed.isNotEmpty()) {
                ids.checkSelection(index.tree(), db.versions().sheets(), closed, target, command)
            }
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
        if (command == Operation.Erase) {
            collectPhotos(getApplication(), db)
            db.pruneSettings(getApplication())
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
        applyDisplay(mapOf("sort${ids.first() > 0}" to Order.Manual.ordinal))
    }

    fun show(sheet: Sheet) = runTask {
        val lock = directory.locks.find { it.id == -sheet.id && it.id !in gate.grants }
        if (lock != null) {
            gate.request = Challenge(lock, GateAction.Open, sheet)
            return@runTask
        }
        db.withTransaction {
            val current = checkNotNull(dao.sheet(sheet.id))
            require(current.deletedAt == null && current.folderId == sheet.folderId)
            val closed = db.locks().ids().toSet() - gate.grants
            require(-sheet.id !in closed && current.folderId !in closed)
            require(current.folderId == null || activeTree(index.tree(), closed).any { it.id == current.folderId })
        }
        val editor = EditorSession(getApplication(), db, sheet, viewModelScope)
        editor.scroll = scroll.getOrPut(sheet.id) { EditorScroll() }
        editor.load()
        directory = Directory(directory.folder, sheet, editor = editor, locks = directory.locks)
    }

    fun saveName(name: String, folder: Boolean, id: Long?, color: Int) = runTask {
        require(id == null || !gate.closed(id))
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

internal fun visibleSheets(sheets: List<Sheet>, tree: List<Folder>, closed: Set<Long>): List<Sheet> {
    val allowed = tree.map { it.id }.toSet() - closed
    return sheets.filter {
        it.demoKey == null && it.deletedAt == null && (it.folderId == null || it.folderId in allowed)
    }
}
