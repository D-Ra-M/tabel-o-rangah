package ru.dram.tabel.nativeapp

import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

class PhotoContrastTest {
    @Test
    fun whiteCloseIconOnBrightestSrgbPhoto() {
        val channel = 1.0 - CLOSE_SCRIM_ALPHA
        val luminance = ((channel + 0.055) / 1.055).pow(2.4)
        val contrast = 1.05 / (luminance + 0.05)
        assertTrue(contrast >= 3.0)
    }
}
