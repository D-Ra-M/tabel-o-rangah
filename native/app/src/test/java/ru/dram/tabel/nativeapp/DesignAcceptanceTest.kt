package ru.dram.tabel.nativeapp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.ceil

class DesignAcceptanceTest {
    @Test
    fun editorAndFolderNavigationAcrossScreenWidths() {
        for (screen in listOf(320, 360, 390, 412, 420, 600, 840)) {
            for (scale in listOf(1f, 1.15f, 1.5f, 2f)) {
                verifyScreen(screen, scale)
            }
        }
    }

    private fun verifyScreen(screen: Int, scale: Float) {
        val width = screen - 52
        // Model four digits with a conservative 10 sp advance and two 4 dp insets.
        val minimum = ceil(40 * scale).toInt() + 8
        val lines = editorLines(width, minimum)
        assertEquals((0..6).toList(), lines.flatten())
        for (line in lines) {
            val gaps = (line.count() - 1) * 4 + if (line.count() == 7) 8 else 0
            assertTrue(width - gaps >= minimum * line.count())
        }
        val catalog = screen - 28
        val buttons = if (compactNavigation(catalog, scale, back = true)) 3 else 6
        assertTrue(catalog - buttons * 48 >= 96)
    }

    @Test
    fun bothThemesSupportFocusAndDestructiveActions() {
        for (dark in listOf(false, true)) {
            val colors = tabelColors(dark)
            assertTrue(colors.primary != colors.error)
            assertTrue(colors.surfaceVariant != colors.primaryContainer)
            assertTrue(colors.surface != colors.primaryContainer)
        }
    }
}
