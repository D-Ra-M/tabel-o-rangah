package ru.dram.tabel.nativeapp

import org.junit.Assert.assertEquals
import org.junit.Test
import ru.dram.tabel.nativeapp.storage.Counts
import ru.dram.tabel.nativeapp.storage.SavedRow
import java.nio.ByteBuffer

class ImportTest {
    @Test
    fun detectProtectionInBothFormats() {
        for (marker in listOf("TB10", "TB11")) {
            val header = marker.toByteArray()
            val stream = ByteBuffer.allocate(12).putInt(STREAM_VERSION).putInt(100).put(header).array()
            assertEquals(marker == "TB11", archiveProtected(header.inputStream()))
            assertEquals(marker == "TB11", archiveProtected(stream.inputStream()))
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun invalidRecordLength() {
        val stream = ByteBuffer.allocate(8).putInt(STREAM_VERSION).putInt(-1).array()
        archiveProtected(stream.inputStream())
    }

    @Test
    fun picturesAreOptionalPerTable() {
        val rows = listOf(SavedRow("Анна", Counts(), null))
        val one = Group("А", rows, mapOf(0 to byteArrayOf(1)))
        val two = one.copy(title = "Б")
        val groups = listOf(one, two)
        val choice = importChoice(groups)
        assertEquals(groups, choice.chosen(groups))
        assertEquals("Анна", choice.cards.first().preview.first().name)
        choice.photos = setOf(1L)
        assertEquals(listOf(one.copy(images = emptyMap()), two), choice.chosen(groups))
        choice.picked = setOf(1L)
        assertEquals(listOf(two), choice.chosen(groups))
    }
}
