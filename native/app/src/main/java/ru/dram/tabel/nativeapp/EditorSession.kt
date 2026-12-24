package ru.dram.tabel.nativeapp

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.room.withTransaction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import ru.dram.tabel.nativeapp.ranking.Standing
import ru.dram.tabel.nativeapp.ranking.calculate
import ru.dram.tabel.nativeapp.ranking.defaults
import ru.dram.tabel.nativeapp.ranking.rank
import ru.dram.tabel.nativeapp.security.PrivateFiles
import ru.dram.tabel.nativeapp.storage.Counts
import ru.dram.tabel.nativeapp.storage.Entry
import ru.dram.tabel.nativeapp.storage.GradeStore
import ru.dram.tabel.nativeapp.storage.Grades
import ru.dram.tabel.nativeapp.storage.Library
import ru.dram.tabel.nativeapp.storage.Photo
import ru.dram.tabel.nativeapp.storage.Sheet
import ru.dram.tabel.nativeapp.storage.TabelDatabase
import ru.dram.tabel.nativeapp.storage.capture

internal const val PERSON_LIMIT = 200
private const val RANK_DELAY = 120L
private const val DIGITS = 4

internal fun validCell(text: String) = text.length <= DIGITS && text.all { it in '0'..'9' }

internal class EditorRow(entry: Entry, file: String?, weights: List<Int> = defaults) {
    val id = entry.grades.participantId
    var name by mutableStateOf(entry.name)
    var photo by mutableStateOf(file)
    var confirmed = entry.grades
    var cells by mutableStateOf(confirmed.counts.values().map { if (it == 0) "" else it.toString() })
    var result by mutableStateOf(calculate(name, confirmed.counts.values(), weights))
    var standing by mutableStateOf<Standing?>(null)

    @Suppress("MagicNumber") // Seven fixed grade columns
    fun counts(): Counts {
        val values = cells.map { it.toIntOrNull() ?: 0 }
        return Counts(values[0], values[1], values[2], values[3], values[4], values[5], values[6])
    }
}

internal class EditorScroll(var index: Int = 0, var offset: Int = 0)

internal class EditorSession(
    private val context: Context,
    private val db: TabelDatabase,
    sheet: Sheet,
    private val scope: CoroutineScope,
) {
    var sheet by mutableStateOf(sheet)
        private set
    val ui = EditorUi()
    val thumbnails = Thumbnails(context)
    private val dao = db.editor()
    private val files = PrivateFiles(context)
    private val grades = GradeStore(db)
    private var dirty = false
    private var checkpoint = false
    private var writingHistory = false
    var historyFailed by mutableStateOf(false)
        private set

    val leave: (() -> Unit) -> Unit = leave@{ close ->
        if (busy || failed) return@leave
        if (!dirty) {
            close()
        } else {
            checkpoint = true
            execute(close) {}
        }
    }

    val saveHistory: () -> Unit = {
        checkpoint = busy || dirty
        if (!busy && !failed && dirty) execute {}
    }
    private val pending = linkedSetOf<EditorRow>()
    private var ranking: Job? = null
    private var original = emptyList<EditorRow>()
    var rows by mutableStateOf(emptyList<EditorRow>())
        private set
    var busy by mutableStateOf(false)
        private set
    var failed by mutableStateOf(false)
        private set
    var scroll = EditorScroll()
    var editing by mutableStateOf(false)
    private var focused by mutableStateOf<Pair<Long, Int>?>(null)
    val activeRow get() = focused?.first
    private val names = linkedMapOf<EditorRow, String>()
    var added by mutableStateOf<Long?>(null)
    private var retry: (suspend () -> Unit)? = null

    var points by mutableStateOf(defaults)
        private set
    val updatePoints: (List<Int>) -> Unit = { values ->
        points = values
        original.forEach { it.result = calculate(it.name, it.counts().values(), values) }
        refresh()
    }

    suspend fun load() {
        points = Display(context).values.first().points(sheet.id)
        original = db.withTransaction {
            val index = db.catalogRows()
            index.pending(sheet.id).forEach { grades.recover(it) }
            val photos = dao.photos(sheet.id).associate { it.participantId to it.fileKey }
            index.entries(sheet.id, -1).map { EditorRow(it, photos[it.grades.participantId], points) }
        }
        rows = original
        refresh()
    }

    fun focus(id: Long, index: Int, active: Boolean) {
        if (active) {
            focused = id to index
            editing = true
        } else if (focused == (id to index)) {
            focused = null
            scope.launch {
                kotlinx.coroutines.yield()
                if (focused == null) {
                    editing = false
                    refresh()
                }
            }
        }
    }

    fun refresh() {
        ranking?.cancel()
        val source = original
        ranking = scope.launch {
            if (editing) kotlinx.coroutines.delay(RANK_DELAY) else kotlinx.coroutines.yield()
            val results = source.map { it.result }
            val order = withContext(Dispatchers.Default) { rank(results) }
            order.forEach { source[it.index].standing = it }
            if (!editing) rows = order.map { source[it.index] }
        }
    }

    fun input(row: EditorRow, index: Int, text: String) {
        if (!validCell(text) || row.cells[index] == text || row !in original) return
        row.cells = row.cells.toMutableList().apply { set(index, text) }
        row.result = calculate(row.name, row.counts().values(), points)
        refresh()
        dirty = true
        pending.add(row)
        if (!busy && !failed) execute {}
    }

    fun renameSheet(value: String) = execute {
        val title = value.trim()
        require(title.length in 1..NAME_LIMIT)
        dirty = true
        sheet = db.withTransaction {
            val library = db.library()
            val current = checkNotNull(library.sheet(sheet.id))
            current.copy(name = title, updatedAt = System.currentTimeMillis()).also { library.update(it) }
        }
    }

    fun name(row: EditorRow?, value: String) {
        if (row == null) {
            execute {
                val name = value.trim()
                require(name.length in 1..PERSON_LIMIT)
                val id = db.withTransaction {
                    Library(db).addParticipant(sheet.id, name, dao.next(sheet.id))
                }
                val created = EditorRow(Entry(name, Grades(id, Counts())), null)
                dirty = true
                original = original + created
                rows = rows + created
                added = id
                refresh()
            }
            return
        }
        val name = value.trim()
        if (name.isEmpty() || name == row.name || row !in original) return
        dirty = true
        names[row] = name
        row.name = name
        row.result = calculate(name, row.counts().values(), points)
        refresh()
        if (!busy && !failed) execute {}
    }

    private suspend fun flush() {
        while (names.isNotEmpty() || pending.isNotEmpty()) {
            if (names.isNotEmpty()) {
                val row = names.keys.first()
                val name = names.getValue(row)
                db.withTransaction {
                    check(dao.rename(sheet.id, row.id, name) == 1)
                    db.rows().touch(sheet.id, System.currentTimeMillis())
                }
                if (names[row] == name) names.remove(row)
            } else {
                val row = pending.first()
                val counts = row.counts()
                if (db.withTransaction { db.journal().pending(row.id) != null }) {
                    row.confirmed = grades.recover(row.id)
                }
                row.confirmed = grades.save(row.confirmed, counts)
                if (row.counts() == counts) pending.remove(row)
            }
        }
    }

    // Keep unsaved input in memory and allow the same operation to be retried.
    @Suppress("TooGenericExceptionCaught")
    private fun execute(onSuccess: (() -> Unit)? = null, action: suspend () -> Unit) {
        if (busy) return
        busy = true
        failed = false
        historyFailed = false
        retry = action
        scope.launch {
            try {
                flush()
                action()
                retry = null
                do {
                    flush()
                    sheet = db.withTransaction { checkNotNull(db.library().sheet(sheet.id)) }
                    if (checkpoint && dirty && canDismiss) {
                        dirty = false
                        checkpoint = false
                        writingHistory = true
                        db.withTransaction { db.capture(sheet.id, points) }
                        writingHistory = false
                    }
                } while (!canDismiss || (checkpoint && dirty))
                checkpoint = false
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (writingHistory) {
                    historyFailed = true
                    dirty = true
                    checkpoint = true
                }
                failed = true
            } finally {
                writingHistory = false
                busy = false
            }
            if (!failed) onSuccess?.invoke()
        }
    }

    val dismissError: () -> Unit = {
        if (canDismiss) {
            if (historyFailed && pending.isEmpty()) dirty = false
            historyFailed = false
            failed = false
            retry = null
        }
    }

    val canDismiss get() = pending.isEmpty() && names.isEmpty()

    val repeatSave: () -> Unit = { execute(action = retry ?: {}) }

    fun remove(ids: Set<Long>) = execute {
        val removed = original.filter { it.id in ids }
        db.withTransaction {
            ids.chunked(SQL_BATCH).forEach { check(dao.remove(sheet.id, it) == it.size) }
            db.rows().touch(sheet.id, System.currentTimeMillis())
        }
        dirty = true
        removed.forEach { it.photo?.let(thumbnails::discard) }
        pending.removeAll(removed.toSet())
        names.keys.removeAll(removed.toSet())
        original = original.filterNot { it.id in ids }
        rows = rows.filterNot { it.id in ids }
        refresh()
    }

    fun photo(row: EditorRow, uri: Uri?) = execute {
        photoPublication.withLock {
            val old = row.photo
            val file = withContext(Dispatchers.IO) { uri?.let { files.put(portrait(context, it)) } }
            // On cancellation Room may already have committed. Collect unreferenced files at startup.
            db.withTransaction {
                dao.clearPhoto(row.id)
                if (file != null) db.rows().add(Photo(row.id, file.toString()))
                db.rows().touch(sheet.id, System.currentTimeMillis())
            }
            old?.let(thumbnails::discard)
            dirty = true
            row.photo = file?.toString()
        }
    }
}
