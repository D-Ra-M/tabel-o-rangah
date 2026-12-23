package ru.dram.tabel.nativeapp

import org.junit.Assert.assertTrue
import org.junit.Test
import ru.dram.tabel.nativeapp.storage.Folder
import ru.dram.tabel.nativeapp.storage.Sheet

class SelectionGuardTest {
    private val tree = listOf(Folder("Корень", id = 1), Folder("Дочь", 1, id = 2))
    private val cards = listOf(Sheet("Таблица", 2, id = 3), Sheet("Свободная", id = 4))

    @Test
    fun rejectsWholeBatchWhenOneAncestorContainsALockedItem() {
        for (command in listOf(Operation.Move, Operation.Trash, Operation.Erase)) {
            for (lock in listOf(2L, -3L)) {
                val failure = runCatching {
                    setOf(-4L, 1L).checkSelection(tree, cards, setOf(lock), null, command)
                }.exceptionOrNull()
                assertTrue(failure is LockedSelectionException)
            }
        }
    }

    @Test
    fun restoresContainerWithoutUnlockingItsChildren() {
        setOf(1L).checkSelection(tree, cards, setOf(-3L), null, Operation.Restore)
        setOf(-4L).checkSelection(tree, cards, setOf(-3L), null, Operation.Trash)
        setOf(1L).checkSelection(tree, cards, emptySet(), null, Operation.Move)
    }

    @Test
    fun blocksStaleTableSelectionAndHiddenDestination() {
        for (ids in listOf(setOf(-3L), setOf(-4L))) {
            val target = if (-4L in ids) 2L else null
            val failure = runCatching {
                ids.checkSelection(tree, cards, setOf(1L), target, Operation.Move)
            }.exceptionOrNull()
            assertTrue(failure is LockedSelectionException)
        }
    }
}
