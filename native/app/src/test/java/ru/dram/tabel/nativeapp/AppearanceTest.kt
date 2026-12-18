package ru.dram.tabel.nativeapp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppearanceTest {
    @Test
    fun unknownAndMissingKeysFollowSystem() {
        assertEquals(Appearance.System, Appearance.read(null))
        assertEquals(Appearance.System, Appearance.read("unknown"))
        assertTrue(Appearance.System.isDark(true))
        assertFalse(Appearance.System.isDark(false))
    }

    @Test
    fun explicitChoiceOverridesDevice() {
        assertTrue(Appearance.Dark.isDark(false))
        assertFalse(Appearance.Light.isDark(true))
    }

    @Test
    fun allChoicesRoundTrip() {
        for (choice in Appearance.entries) assertEquals(choice, Appearance.read(choice.name))
    }
}
