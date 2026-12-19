package ru.dram.tabel.nativeapp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.dram.tabel.nativeapp.storage.Counts
import ru.dram.tabel.nativeapp.storage.Entry
import ru.dram.tabel.nativeapp.storage.Grades

class EditorTest {
    @Test
    fun onlyWholeCountsAndBlankAreAllowed() {
        listOf("", "0", "0123", "9999").forEach { assertTrue(validCell(it)) }
        listOf("-1", "1.5", "2,5", "10000", " ", "2a").forEach { assertFalse(validCell(it)) }
    }

    @Test
    fun allSevenColumnsRoundTrip() {
        val counts = Counts(0, 1, 23, 456, 7890, 5, 6)
        val row = EditorRow(Entry("Test", Grades(1L, counts)), null)
        assertEquals("", row.cells.first())
        assertEquals(counts, row.counts())
    }
}
