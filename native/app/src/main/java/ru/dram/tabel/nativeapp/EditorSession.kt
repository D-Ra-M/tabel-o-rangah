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
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import ru.dram.tabel.nativeapp.ranking.Standing
import ru.dram.tabel.nativeapp.ranking.calculate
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
import java.util.UUID

internal const val PERSON_LIMIT = 200
private const val DIGITS = 4

internal fun validCell(text: String) = text.length <= DIGITS && text.all { it in '0'..'9' }

internal class EditorRow(entry: Entry, file: String?) {
    val id = entry.grades.participantId
    var name by mutableStateOf(entry.name)
    var photo by mutableStateOf(file)
    var confirmed = entry.grades
    var cells by mutableStateOf(confirmed.counts.values().map { if (it == 0) "" else it.toString() })
    var result by mutableStateOf(calculate(name, confirmed.counts.values()))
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
    val sheet: Sheet,
    private val scope: CoroutineScope,
) {
    val thumbnails = Thumbnails(context)
    private val dao = db.editor()
    private val files = PrivateFiles(context)
    private val grades = GradeStore(db)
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
    private var focused: Pair<Long, Int>? = null
    var added by mutableStateOf<Long?>(null)
    private var retry: (suspend () -> Unit)? = null

    suspend fun load() {
        original = db.withTransaction {
            val index = db.catalogRows()
            index.pending(sheet.id).forEach { grades.recover(it) }
            val photos = dao.photos(sheet.id).associate { it.participantId to it.fileKey }
            index.entries(sheet.id, -1).map { EditorRow(it, photos[it.grades.participantId]) }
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
        val results = source.map { it.result }
        ranking = scope.launch {
            val order = withContext(Dispatchers.Default) { rank(results) }
            order.forEach { source[it.index].standing = it }
            if (!editing) rows = order.map { source[it.index] }
        }
    }

    fun input(row: EditorRow, index: Int, text: String) {
        if (!validCell(text) || row.cells[index] == text) return
        row.cells = row.cells.toMutableList().apply { set(index, text) }
        row.result = calculate(row.name, row.counts().values())
        refresh()
        pending.add(row)
        if (!busy && !failed) execute {}
    }

    private suspend fun flush() {
        while (pending.isNotEmpty()) {
            val row = pending.first()
            val counts = row.counts()
            if (db.withTransaction { db.journal().pending(row.id) != null }) row.confirmed = grades.recover(row.id)
            row.confirmed = grades.save(row.confirmed, counts)
            if (row.counts() == counts) pending.remove(row)
        }
    }

    // Keep unsaved input in memory and allow the same operation to be retried.
    @Suppress("TooGenericExceptionCaught")
    private fun execute(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        failed = false
        retry = action
        scope.launch {
            try {
                flush()
                action()
                retry = null
                flush()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                failed = true
            } finally {
                busy = false
            }
        }
    }

    fun dismissError() {
        if (pending.isEmpty()) {
            failed = false
            retry = null
        }
    }

    val canDismiss get() = pending.isEmpty()

    val repeatSave: () -> Unit = { execute(retry ?: {}) }

    fun name(row: EditorRow?, value: String) = execute {
        val name = value.trim()
        require(name.length in 1..PERSON_LIMIT)
        if (row == null) {
            val id = db.withTransaction {
                Library(db).addParticipant(sheet.id, name, dao.next(sheet.id))
            }
            val created = EditorRow(Entry(name, Grades(id, Counts())), null)
            original = original + created
            rows = rows + created
            added = id
        } else {
            db.withTransaction {
                check(dao.rename(sheet.id, row.id, name) == 1)
                db.rows().touch(sheet.id, System.currentTimeMillis())
            }
            row.name = name
        }
        refresh()
    }

    fun remove(ids: Set<Long>) = execute {
        val removed = original.filter { it.id in ids }
        db.withTransaction {
            ids.chunked(SQL_BATCH).forEach { check(dao.remove(sheet.id, it) == it.size) }
            db.rows().touch(sheet.id, System.currentTimeMillis())
        }
        removed.forEach { it.photo?.let(thumbnails::discard) }
        pending.removeAll(removed.toSet())
        original = original.filterNot { it.id in ids }
        rows = rows.filterNot { it.id in ids }
        refresh()
        withContext(Dispatchers.IO) { removed.forEach { it.photo?.let { key -> files.remove(UUID.fromString(key)) } } }
    }

    fun photo(row: EditorRow, uri: Uri?) = execute {
        photoPublication.withLock {
            val old = row.photo
            val file = withContext(Dispatchers.IO) { uri?.let { files.put(portrait(context, it)) } }
            var committed = false
            try {
                db.withTransaction {
                    dao.clearPhoto(row.id)
                    if (file != null) db.rows().add(Photo(row.id, file.toString()))
                    db.rows().touch(sheet.id, System.currentTimeMillis())
                }
                committed = true
                old?.let(thumbnails::discard)
                row.photo = file?.toString()
            } finally {
                withContext(Dispatchers.IO) {
                    if (!committed && file != null) files.remove(file)
                    if (committed && old != null) files.remove(UUID.fromString(old))
                }
            }
        }
    }
}
