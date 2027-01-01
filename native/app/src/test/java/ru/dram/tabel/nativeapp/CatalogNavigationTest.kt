package ru.dram.tabel.nativeapp

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogNavigationTest {
    @Test
    fun keepsFolderShortcutAtRootAndProtectsNestedTitle() {
        for (screen in listOf(320, 360, 390)) {
            assertFalse(compactNavigation(screen - 28, 1f, back = false))
            assertTrue(compactNavigation(screen - 28, 1f, back = true))
        }
    }

    @Test
    fun reservesMoreTitleRoomAtLargeFontSizes() {
        assertFalse(compactNavigation(384, 1f, back = true))
        assertTrue(compactNavigation(384, 1.5f, back = true))
        assertTrue(compactNavigation(332, 2f, back = false))
        assertFalse(compactNavigation(600, 2f, back = true))
    }
}
