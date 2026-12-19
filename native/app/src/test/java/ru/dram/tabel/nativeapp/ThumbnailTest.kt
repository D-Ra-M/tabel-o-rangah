package ru.dram.tabel.nativeapp

import org.junit.Assert.assertEquals
import org.junit.Test

class ThumbnailTest {
    @Test
    fun budgetAccountsForLowRamAndHeapSize() {
        val mib = 1024 * 1024
        assertEquals(mib, cacheLimit(32L * mib, true))
        assertEquals(2 * mib, cacheLimit(512L * mib, true))
        assertEquals(4 * mib, cacheLimit(128L * mib, false))
        assertEquals(8 * mib, cacheLimit(512L * mib, false))
    }

    @Test
    fun decoderUsesLargestAdequatePowerOfTwo() {
        assertEquals(4, sampleSize(400, 72))
        assertEquals(2, sampleSize(400, 144))
        assertEquals(1, sampleSize(400, 216))
        assertEquals(1, sampleSize(16, 72))
    }
}
