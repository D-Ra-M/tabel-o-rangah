package ru.dram.tabel.nativeapp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorLayoutTest {
    @Test
    fun lastRowDeletionIsDistinctFromClearing() {
        assertEquals("Удалить строку", removalTitle(1, false))
        assertEquals("Очистить таблицу", removalTitle(1, true))
        assertTrue(removalMessage(1, false).startsWith("Строка и её фотография"))
        assertTrue(removalMessage(1, true).startsWith("Строки и их фотографии"))
        assertTrue(removalMessage(2, false).startsWith("Выбрано 2."))
    }

    @Test
    fun hintOnlyForAbbreviatedAttendance() {
        assertTrue(showAttendanceHint(editorLines(368, 48), 5))
        assertTrue(!showAttendanceHint(editorLines(368, 48), 4))
        assertTrue(!showAttendanceHint(editorLines(367, 48), 6))
    }

    @Test
    fun fitsExactlyWithAnExtraGapBeforeAttendance() {
        assertEquals(listOf(0..6), editorLines(368, 48))
        assertEquals(listOf(0..4, 5..6), editorLines(367, 48))
        assertEquals(listOf(0..4, 5..6), editorLines(268, 48))
        assertEquals(listOf(0..2, 3..4, 5..6), editorLines(268, 64))
    }

    @Test
    fun preservesOrderAndMinimumWidthAcrossFontSizes() {
        for (minimum in 48..100) {
            for (width in 180..600) {
                verifyLayout(width, minimum)
            }
        }
    }

    private fun verifyLayout(width: Int, minimum: Int) {
        val lines = editorLines(width, minimum)
        assertEquals((0..6).toList(), lines.flatten())
        lines.forEach { line ->
            val count = line.count()
            val gap = (count - 1) * 4 + if (count == 7) 8 else 0
            assertTrue(width >= count * minimum + gap)
            assertTrue(count == 7 || line.last < 5 || line.first >= 5)
        }
    }

    @Test
    fun announcesAttendanceByMeaning() {
        assertEquals("Опоздание", cellDescription(5, "О"))
        assertEquals("Не был", cellDescription(6, "Н"))
        assertEquals("Оценка 1", cellDescription(4, "1"))
    }
}
