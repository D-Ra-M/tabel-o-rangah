package ru.dram.tabel.nativeapp

import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.preferencesOf
import org.junit.Assert.assertEquals
import org.junit.Test
import ru.dram.tabel.nativeapp.storage.Folder
import ru.dram.tabel.nativeapp.storage.Sheet

class CatalogTest {
    @Test
    fun eachFolderKeepsItsOwnGridChoices() {
        val prefs = preferencesOf(
            intPreferencesKey(gridKey(true, null)) to 0,
            intPreferencesKey(gridKey(false, 1L)) to 1,
            intPreferencesKey(gridKey(true, 2L)) to 0
        )
        assertEquals(false, prefs.layout(true).grid)
        assertEquals(true, prefs.layout(true, 1L).grid)
        assertEquals(true, prefs.layout(false, 1L).grid)
        assertEquals(false, prefs.layout(true, 2L).grid)
        assertEquals(false, prefs.layout(false, 2L).grid)
    }

    @Test
    fun tappingDestinationTwiceClearsIt() {
        assertEquals(null, destination(-1L, null))
        assertEquals(-1L, destination(null, null))
        assertEquals(2L, destination(null, 2L))
        assertEquals(-1L, destination(2L, 2L))
    }

    @Test
    fun archiveNamesKeepOneExtension() {
        assertEquals("Матч.tabel", archiveName(" Матч "))
        assertEquals("Тур_1.tabel", archiveName("Тур/1.tabel"))
    }

    @Test
    fun globalSearchSkipsTrashLockedAndHiddenFolders() {
        val tree = listOf(Folder("Open", id = 1), Folder("Locked", id = 2))
        val root = Sheet("Root")
        val nested = Sheet("Nested", folderId = 1)
        val rows = listOf(root, nested, Sheet("Private", 2), Sheet("Hidden", 3), Sheet("Trash", deletedAt = 1))
        assertEquals(listOf(root, nested), visibleSheets(rows, tree, setOf(2L)))
    }

    @Test
    fun countsIncludeEveryVisibleDescendant() {
        val folders = listOf(Folder("A", id = 1), Folder("B", 1, id = 2), Folder("C", 2, id = 3))
        val result = totals(folders, listOf(1L, 3L, 3L))
        assertEquals("Папок 2 · Таблиц 3", result[1L]?.caption())
        assertEquals("Папок 0 · Таблиц 2", result[3L]?.caption())
    }

    @Test
    fun preferencesAreIndependentAndManualOrderIsStable() {
        val prefs = preferencesOf(
            intPreferencesKey("gridtrue") to 1,
            intPreferencesKey("sortfalse") to Order.Manual.ordinal,
            intPreferencesKey("viewTab") to 1,
        )
        assertEquals(0, prefs.value("sortTab"))
        assertEquals(1, prefs.value("viewTab"))
        assertEquals(true, prefs.layout(true).grid)
        assertEquals(false, prefs.layout(false).grid)
        val items = listOf(Item(-1, "Я"), Item(-2, "А"))
        assertEquals(items, prefs.layout(false).arrange(items))
        assertEquals(items.reversed(), Layout(false, Order.Name, false).arrange(items))
    }

    @Test
    fun draggingKeepsOtherSectionIntact() {
        val items = listOf(Item(1, "A"), Item(-1, "B"), Item(-2, "C"))
        assertEquals(listOf(-2L, -1L), reordered(items, -1, -2))
        assertEquals(null, reordered(items, -1, 1))
    }

    @Test
    fun draggingCannotInsertAnUnknownItemOrMixSections() {
        val list = listOf(Item(1, "A"), Item(2, "B"), Item(-2, "Table"))
        assertEquals(null, reordered(list, 4, 1))
        assertEquals(null, reordered(list, 1, -2))
        assertEquals(listOf(2L, 1L), reordered(list, 2, 1))
    }

    @Test
    fun folderActivityIsIndependentOfCreationOrder() {
        val list = listOf(Item(1, "A", lastActivity = 100), Item(2, "B", lastActivity = 10))
        assertEquals(list, Layout(true, Order.Updated, false).arrange(list))
        assertEquals(list.reversed(), Layout(true, Order.Updated, true).arrange(list))
        assertEquals(list.reversed(), Layout(true, Order.Created, false).arrange(list))
    }

    @Test
    fun groupingFollowsSelectedTimestamp() {
        val cards = listOf(1L, 2L).map { id ->
            val sheet = ru.dram.tabel.nativeapp.storage.Sheet("Sheet", createdAt = 0, updatedAt = id * 172800000)
            Item(-id, sheet.name, card = CardData(sheet, emptyList(), 0))
        }
        assertEquals(2, groupDays(cards, Order.Updated).size)
        assertEquals(1, groupDays(cards, Order.Created).size)
        assertEquals(mapOf("" to cards), groupDays(cards, Order.Manual))
    }
}
