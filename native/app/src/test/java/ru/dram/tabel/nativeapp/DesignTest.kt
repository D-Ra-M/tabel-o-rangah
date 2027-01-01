package ru.dram.tabel.nativeapp

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DesignTest {
    @Test
    fun readableContentInBothThemes() {
        for (dark in listOf(false, true)) {
            val colors = tabelColors(dark)
            assertNotEquals(colors.surface, colors.surfaceVariant)
            checkContrast(colors.onSurface, colors.surfaceVariant)
            checkContrast(colors.onSurfaceVariant, colors.surface)
            checkContrast(colors.primary, colors.primaryContainer)
            checkContrast(colors.onPrimary, colors.primary)
            checkContrast(colors.onError, colors.error)
            checkContrast(colors.error, colors.surface)
            checkContrast(colors.outline, colors.surface)
            checkContrast(colors.onSurface, colors.primaryContainer)
            checkContrast(colors.primary, colors.surface)
            checkContrast(colors.onSurfaceVariant, colors.surfaceVariant)
            checkContrast(colors.inverseOnSurface, colors.inverseSurface)
            checkContrast(colors.outline, colors.surfaceVariant, 3f)
        }
    }

    @Test
    fun compactTextHasRoomForMultipleLines() {
        val type = tabelTypography
        for (style in listOf(type.bodySmall, type.labelMedium, type.headlineLarge)) {
            assertTrue(style.lineHeight.value >= style.fontSize.value * 1.2f)
        }
    }

    private fun checkContrast(foreground: Color, background: Color, minimum: Float = 4.5f) {
        val first = foreground.luminance()
        val second = background.luminance()
        val ratio = (maxOf(first, second) + 0.05f) / (minOf(first, second) + 0.05f)
        assertTrue("Contrast $ratio below $minimum for $foreground on $background", ratio >= minimum)
    }
}
