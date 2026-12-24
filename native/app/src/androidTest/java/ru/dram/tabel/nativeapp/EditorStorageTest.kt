package ru.dram.tabel.nativeapp

import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.dram.tabel.nativeapp.storage.Counts
import ru.dram.tabel.nativeapp.storage.Grades
import ru.dram.tabel.nativeapp.storage.Participant
import ru.dram.tabel.nativeapp.storage.Sheet
import ru.dram.tabel.nativeapp.storage.TabelDatabase
import ru.dram.tabel.nativeapp.storage.size
import java.util.UUID

class EditorStorageTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val filename = "editor-${UUID.randomUUID()}.db"
    private var db = open()
    private fun open() = Room.databaseBuilder(context, TabelDatabase::class.java, filename).build()

    @After
    fun cleanup() {
        db.close()
        context.deleteDatabase(filename)
    }

    private suspend fun CoroutineScope.editor(size: Int): EditorSession {
        val sheet = db.withTransaction {
            val id = db.library().add(Sheet("Test"))
            repeat(size) {
                val row = db.rows().add(Participant(id, "Item $it", it.toLong()))
                db.rows().add(Grades(row, Counts()))
            }
            checkNotNull(db.library().sheet(id))
        }
        return EditorSession(context, db, sheet, this).apply { load() }
    }

    private suspend fun EditorSession.waitSaved() {
        withTimeout(30_000) { while (busy) delay(10) }
        assertFalse(failed)
    }

    @Test
    fun inlineNameAndGradeSurviveTogether() = runBlocking {
        val session = editor(1)
        val row = session.rows.single()
        session.focus(row.id, -1, true)
        assertEquals(row.id, session.activeRow)
        session.input(row, 0, "35")
        session.name(row, "  Ирина  ")
        session.focus(row.id, -1, false)
        session.waitSaved()
        session.renameSheet("Группа")
        session.waitSaved()
        val sheet = checkNotNull(db.library().sheet(session.sheet.id))
        assertEquals("Группа", sheet.name)
        val restored = EditorSession(context, db, sheet, this)
        restored.load()
        assertEquals("Ирина", restored.rows.single().name)
        assertEquals("35", restored.rows.single().cells.first())
    }

    @Test
    fun onlyChangedSessionsCreateHistory() = runBlocking {
        val session = editor(1)
        val row = session.rows.single()
        session.input(row, 0, "4")
        session.waitSaved()
        session.input(row, 0, "45")
        session.name(row, "Мария")
        session.waitSaved()
        val id = session.sheet.id
        assertTrue(db.versions().list(id).isEmpty())
        session.saveHistory()
        session.waitSaved()
        val stamp = db.versions().list(id).single()
        assertEquals("Мария", db.versions().page(stamp.id, id).rows.single().name)
        session.saveHistory()
        session.waitSaved()
        assertEquals(1, db.versions().list(id).size)
        session.input(row, 0, "46")
        session.saveHistory()
        session.waitSaved()
        assertEquals(2, db.versions().list(id).size)
    }

    @Test
    fun rapidInputSurvivesReopeningLargeTable() = runBlocking {
        val session = editor(1000)
        session.editing = true
        val rows = listOf(498, 499, 500, 999).map { session.rows[it] }
        for (row in rows) {
            for (text in listOf("1", "12", "123", "1234", "10000", "-2", "1.5")) session.input(row, 0, text)
            session.input(row, 1, "7")
            session.input(row, 6, "3")
        }
        session.waitSaved()
        db.close()
        db = open()
        val restored = EditorSession(context, db, session.sheet, this)
        restored.load()
        assertEquals(1000, restored.rows.size)
        val changed = restored.rows.filter { candidate -> rows.any { it.id == candidate.id } }
        assertEquals(4, changed.size)
        changed.forEach { assertEquals(Counts(five = 1234, four = 7, absent = 3), it.counts()) }
        restored.name(changed.first(), "Я".repeat(200))
        restored.waitSaved()
        restored.remove(changed.takeLast(2).map { it.id }.toSet())
        restored.waitSaved()
        assertEquals(998, db.catalogRows().size(session.sheet.id))
        restored.remove(restored.rows.map { it.id }.toSet())
        restored.waitSaved()
        assertEquals(0, db.catalogRows().size(session.sheet.id))
    }

    @Test
    fun rejectedWriteKeepsInputForRetry() = runBlocking {
        val session = editor(1)
        val row = session.rows.single()
        val sql = db.openHelper.writableDatabase
        sql.execSQL("CREATE TRIGGER reject BEFORE UPDATE ON grades BEGIN SELECT RAISE(ABORT, 'no space'); END")
        session.input(row, 0, "35")
        withTimeout(30_000) { while (session.busy) delay(10) }
        assertTrue(session.failed)
        assertEquals("35", row.cells.first())
        assertEquals(0, db.rows().grades(row.id).counts.five)
        sql.execSQL("DROP TRIGGER reject")
        session.repeatSave()
        session.waitSaved()
        assertEquals(35, db.rows().grades(row.id).counts.five)
    }

    // The name field reports its draft when the card of a deleted row leaves the screen.
    @Test
    fun editsOfDeletedRowDoNotBlockSaving() = runBlocking {
        val session = editor(2)
        val row = session.rows.first()
        session.remove(setOf(row.id))
        session.waitSaved()
        session.name(row, "Позднее имя")
        session.input(row, 0, "5")
        session.waitSaved()
        assertTrue(session.canDismiss)
        assertEquals(1, db.catalogRows().size(session.sheet.id))
    }
}
