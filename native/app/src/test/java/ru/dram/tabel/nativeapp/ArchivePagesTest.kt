package ru.dram.tabel.nativeapp

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import ru.dram.tabel.nativeapp.storage.Counts
import ru.dram.tabel.nativeapp.storage.Draft
import ru.dram.tabel.nativeapp.storage.Grades
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import java.nio.ByteBuffer

class ArchivePagesTest {
    @get:Rule
    val temporary = TemporaryFolder()

    @Test
    fun conflictKeepsBothVersionsAndCompatibleDraftIsIncluded() {
        val saved = Grades(1, Counts(five = 1), 2)
        val draft = Draft(1, 1, Counts(five = 3))
        assertEquals(saved.counts, archiveCounts(saved, draft, false))
        assertEquals(draft.counts, archiveCounts(saved, draft, true))
        assertEquals(draft.counts, archiveCounts(saved, draft.copy(baseRevision = 2), false))
        assertEquals(saved.counts, archiveCounts(saved, null, true))
        assertEquals(NAME_LIMIT, draftTitle("А".repeat(NAME_LIMIT)).length)
        assertTrue(draftTitle("Класс").endsWith("(Черновик)"))
    }

    @Test
    fun pagedArchiveHeaderRecognized() {
        val bytes = ByteBuffer.allocate(12).putInt(PAGED_VERSION).putInt(100).put("TB11".toByteArray()).array()
        assertTrue(archiveProtected(bytes.inputStream()))
    }

    @Test
    fun failedPreparationDoesNotOpenDestination() = runBlocking {
        var opened = false
        val error = runCatching {
            stagedArchive(temporary.root, {
                it.write(1)
                error("last table")
            }) {
                opened = true
                ByteArrayOutputStream()
            }
        }
        assertTrue(error.isFailure)
        assertFalse(opened)
        assertTrue(temporary.root.list().orEmpty().isEmpty())
    }

    @Test
    fun stagedBytesMatchDestination() = runBlocking {
        val bytes = ByteArray(100001) { it.toByte() }
        val destination = ByteArrayOutputStream()
        stagedArchive(temporary.root, { it.write(bytes) }) { destination }
        assertArrayEquals(bytes, destination.toByteArray())
        assertTrue(temporary.root.list().orEmpty().isEmpty())
    }

    @Test
    fun providerFailureClosesOutputAndDropsTemporaryData() = runBlocking {
        var closed = false
        val destination = object : OutputStream() {
            override fun write(b: Int) = throw IOException("quota")
            override fun close() { closed = true }
        }
        val error = runCatching {
            stagedArchive(temporary.root, { it.write(ByteArray(8193)) }) { destination }
        }
        assertTrue(error.exceptionOrNull() is IOException)
        assertTrue(closed)
        assertTrue(temporary.root.list().orEmpty().isEmpty())
    }
}
