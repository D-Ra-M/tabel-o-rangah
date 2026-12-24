package ru.dram.tabel.nativeapp

import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.dram.tabel.nativeapp.storage.Counts
import ru.dram.tabel.nativeapp.storage.Library
import ru.dram.tabel.nativeapp.storage.SavedRow
import ru.dram.tabel.nativeapp.storage.Selection
import ru.dram.tabel.nativeapp.storage.Snapshot
import ru.dram.tabel.nativeapp.storage.TabelDatabase
import ru.dram.tabel.nativeapp.storage.capture
import ru.dram.tabel.nativeapp.storage.prune
import ru.dram.tabel.nativeapp.storage.verifyIntegrity

class BetaTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val db = Room.inMemoryDatabaseBuilder(context, TabelDatabase::class.java).build()
    private val importer = Importer(context, db)
    private val person = SavedRow("Я".repeat(PERSON_LIMIT), Counts(five = 9999, absent = 9999), null)

    @After
    fun close() = db.close()

    @Test
    fun largeHistoryAndRetention() = runBlocking {
        val people = List(5000) { person.copy(name = it.toString() + person.name.drop(5)) }
        importer.load(listOf(Group("Т".repeat(NAME_LIMIT), people)), null)
        val sheet = db.versions().sheets().single().id
        db.withTransaction {
            db.capture(sheet)
            db.versions().add(Snapshot(sheet, 1, byteArrayOf(), ""))
            db.prune()
        }
        val stamp = db.versions().list(sheet).single()
        val previous = db.versions().page(stamp.id, sheet).rows
        assertEquals(people, previous)
        db.withTransaction { db.catalogRows().eraseSheets(listOf(sheet)) }
        assertEquals(stamp, db.versions().list(sheet).single())
        Library(db).trash(Selection(sheets = setOf(sheet)))
        assertEquals(stamp, db.versions().list(sheet).single())
        db.withTransaction { db.catalogRows().eraseSheets(listOf(sheet)) }
        assertTrue(db.versions().list(sheet).isEmpty())
        db.verifyIntegrity()
    }

    @Test
    fun brokenPhotoRollsBackAllTables() = runBlocking {
        val group = Group("Тест", listOf(person))
        val bad = group.copy(images = mapOf(0 to byteArrayOf(1, 2, 3)))
        assertTrue(runCatching { importer.load(listOf(group, bad), null) }.isFailure)
        assertTrue(db.versions().sheets().isEmpty())
    }

    @Test
    fun rejectAmbiguousJsonAndExcessNesting() {
        val duplicate = """{"rows":[],"rows":[]}"""
        val nested = """{"rows":""" + "[".repeat(30) + "]".repeat(30) + "}"
        for (text in listOf(duplicate, nested, """{"rows":[]}[]""")) {
            assertTrue(runCatching { parseDocument(text.toByteArray()) }.isFailure)
        }
    }
}
