package ru.dram.tabel.nativeapp.storage

import androidx.room.withTransaction
import java.util.concurrent.TimeUnit

data class Selection(val folders: Set<Long> = emptySet(), val sheets: Set<Long> = emptySet())

internal fun LibraryDao.validatePath(parent: Long?, excluded: Set<Long> = emptySet()) {
    val visited = mutableSetOf<Long>()
    var node = parent
    while (node != null) {
        require(node !in excluded && visited.add(node)) { "Folder cycle" }
        val folder = requireNotNull(folder(node))
        require(folder.deletedAt == null) { "Folder is in trash" }
        node = folder.parentId
    }
}

class Library(private val db: TabelDatabase) {
    private val dao = db.library()

    suspend fun createFolder(name: String, parent: Long? = null) = db.withTransaction {
        dao.validatePath(parent)
        dao.add(Folder(title(name), parent))
    }

    suspend fun createSheet(name: String, parent: Long? = null) = db.withTransaction {
        dao.validatePath(parent)
        dao.add(Sheet(title(name), parent))
    }

    suspend fun addParticipant(sheetId: Long, name: String, position: Long, counts: Counts = Counts()) =
        db.withTransaction {
            val sheet = requireNotNull(dao.sheet(sheetId))
            require(sheet.deletedAt == null)
            dao.validatePath(sheet.folderId)
            val rows = db.rows()
            val id = rows.add(Participant(sheetId, name, position))
            rows.add(Grades(id, counts))
            rows.touch(sheetId, System.currentTimeMillis())
            id
        }

    suspend fun move(items: Selection, parent: Long?) = db.withTransaction {
        dao.validatePath(parent, items.folders)
        items.folders.forEach {
            val folder = requireNotNull(dao.folder(it))
            dao.validatePath(folder.id)
            dao.update(folder.copy(parentId = parent))
        }
        items.sheets.forEach {
            val sheet = requireNotNull(dao.sheet(it))
            require(sheet.deletedAt == null)
            dao.validatePath(sheet.folderId)
            dao.update(sheet.copy(folderId = parent))
        }
    }

    suspend fun trash(items: Selection, now: Long = System.currentTimeMillis()) = setDeletion(items, now)

    suspend fun restore(items: Selection) = db.withTransaction {
        setDeletion(items, null)
        // If a parent remains in the bin, make the restored item reachable at the root.
        items.folders.forEach {
            val node = requireNotNull(dao.folder(it))
            if (hidden(node.parentId)) dao.update(node.copy(parentId = null))
        }
        items.sheets.forEach {
            val node = requireNotNull(dao.sheet(it))
            if (hidden(node.folderId)) dao.update(node.copy(folderId = null))
        }
    }

    private fun hidden(parent: Long?): Boolean {
        var current = parent
        val seen = mutableSetOf<Long>()
        while (current != null) {
            check(seen.add(current))
            val node = requireNotNull(dao.folder(current))
            if (node.deletedAt != null) return true
            current = node.parentId
        }
        return false
    }

    private suspend fun setDeletion(items: Selection, time: Long?) = db.withTransaction {
        items.folders.forEach {
            val folder = requireNotNull(dao.folder(it))
            require((folder.deletedAt == null) != (time == null))
            dao.update(folder.copy(deletedAt = time))
        }
        items.sheets.forEach {
            val sheet = requireNotNull(dao.sheet(it))
            require((sheet.deletedAt == null) != (time == null))
            dao.update(sheet.copy(deletedAt = time))
        }
    }

    suspend fun cleanup(now: Long = System.currentTimeMillis()) = db.withTransaction {
        db.prune()
        val cutoff = now - TimeUnit.DAYS.toMillis(TRASH_DAYS)
        dao.purgeSheets(cutoff)
        dao.purgeFolders(cutoff)
        db.journal().expire(now - TimeUnit.DAYS.toMillis(HISTORY_DAYS))
    }

    private fun title(value: String) = value.trim().also { require(it.length in 1..TITLE_LIMIT) }

    private companion object {
        const val TITLE_LIMIT = 60
        const val TRASH_DAYS = 30L
        const val HISTORY_DAYS = 7L
    }
}
