package ru.dram.tabel.nativeapp

import ru.dram.tabel.nativeapp.storage.Folder
import ru.dram.tabel.nativeapp.storage.Sheet

// Keep the original display order. A child can precede its parent in the SQL result.
internal fun activeTree(folders: List<Folder>, closed: Set<Long>): List<Folder> {
    val children = folders.filter { it.deletedAt == null }.groupBy { it.parentId }
    val reachable = mutableSetOf<Long>()
    val pending = ArrayDeque(children[null].orEmpty())
    while (pending.isNotEmpty()) {
        val id = pending.removeFirst().id
        if (reachable.add(id) && id !in closed) pending.addAll(children[id].orEmpty())
    }
    return folders.filter { it.id in reachable }
}

// Folder IDs are positive, table lock IDs are negative. Include deleted children too.
internal fun protectedAncestors(
    folders: List<Folder>,
    sheets: List<Sheet>,
    locks: Set<Long>
): Set<Long> {
    val parents = folders.associate { it.id to it.parentId }
    val roots = locks.filter { it > 0 } + sheets.filter { -it.id in locks }.mapNotNull { it.folderId }
    val protected = mutableSetOf<Long>()
    for (root in roots) {
        var current: Long? = root
        while (current != null && protected.add(current)) current = parents[current]
    }
    return protected
}

internal class LockedSelectionException : IllegalStateException()

internal fun Set<Long>.checkSelection(
    folders: List<Folder>,
    sheets: List<Sheet>,
    closed: Set<Long>,
    target: Long?,
    command: Operation
) {
    if (closed.isEmpty()) return
    val ids = this
    val blocked = hiddenFolders(folders, closed) + closed
    val inaccessible = target in blocked || ids.any { it in blocked } ||
        sheets.any { -it.id in ids && it.folderId in blocked }
    if (inaccessible) throw LockedSelectionException()
    if (command != Operation.Restore && ids.any { it > 0 }) {
        val ancestors = protectedAncestors(folders, sheets, closed)
        if (ids.any { it in ancestors }) throw LockedSelectionException()
    }
}
