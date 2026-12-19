package ru.dram.tabel.nativeapp

import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.preferencesOf
import org.junit.Assert.assertEquals
import org.junit.Test
import ru.dram.tabel.nativeapp.storage.Folder

class CatalogTest {
    @Test
    fun countsIncludeEveryVisibleDescendant() {
        val folders = listOf(Folder("A", id = 1), Folder("B", 1, id = 2), Folder("C", 2, id = 3))
        val result = totals(folders, listOf(1L, 3L, 3L))
        assertEquals("Папок 2 · Таблиц 3", result[1L])
        assertEquals("Папок 0 · Таблиц 2", result[3L])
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
}
