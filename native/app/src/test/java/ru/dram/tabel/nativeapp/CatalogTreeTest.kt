package ru.dram.tabel.nativeapp

import org.junit.Assert.assertEquals
import org.junit.Test
import ru.dram.tabel.nativeapp.storage.Folder
import ru.dram.tabel.nativeapp.storage.Sheet

class CatalogTreeTest {
    private val root = Folder("Школа", id = 1)
    private val child = Folder("7А", parentId = 1, id = 2)
    private val leaf = Folder("Итоги", parentId = 2, id = 3)
    private val other = Folder("Архив", id = 4)

    @Test
    fun deletingRootHidesDescendantsFromSearchAndTotals() {
        val tree = activeTree(listOf(leaf, child, other, root.copy(deletedAt = 1)), emptySet())
        val sheets = listOf(Sheet("Скрыта", 3), Sheet("Видна", 4))
        assertEquals(listOf(other), tree)
        assertEquals(listOf(sheets.last()), visibleSheets(sheets, tree, emptySet()))
        assertEquals(setOf(4L), totals(tree, listOf(3, 4)).keys)
    }

    @Test
    fun restoringRootKeepsIndependentDeletionsAndOrder() {
        val tree = activeTree(listOf(leaf.copy(deletedAt = 1), child, root), emptySet())
        assertEquals(listOf(child, root), tree)
    }

    @Test
    fun lockedNodeRemainsVisibleButCannotExposeChildren() {
        val nodes = listOf(leaf, child, root)
        assertEquals(listOf(child, root), activeTree(nodes, setOf(2L)))
        assertEquals(nodes, activeTree(nodes, emptySet()))
    }

    @Test
    fun orphanAndCycleAreUnreachable() {
        assertEquals(emptyList<Folder>(), activeTree(listOf(child, leaf), emptySet()))
        assertEquals(emptyList<Folder>(), activeTree(listOf(child.copy(parentId = 3), leaf), emptySet()))
    }

    @Test
    fun tableLockCoversEveryAncestorIncludingDeletedOnes() {
        val folders = listOf(root.copy(deletedAt = 1), child, leaf, other)
        val sheets = listOf(Sheet("Итоги", 3, id = 4), Sheet("Корень", id = 5))
        assertEquals(setOf(1L, 2L, 3L), protectedAncestors(folders, sheets, setOf(-4L, -5L)))
        assertEquals(setOf(1L, 2L), protectedAncestors(folders, sheets, setOf(2L)))
        assertEquals(emptySet<Long>(), protectedAncestors(folders, sheets, emptySet()))
    }
}
