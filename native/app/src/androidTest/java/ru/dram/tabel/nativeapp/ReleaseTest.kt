package ru.dram.tabel.nativeapp

import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.dram.tabel.nativeapp.security.FolderProtection
import ru.dram.tabel.nativeapp.security.Kind
import ru.dram.tabel.nativeapp.security.uptime
import ru.dram.tabel.nativeapp.security.Verdict
import ru.dram.tabel.nativeapp.storage.Counts
import ru.dram.tabel.nativeapp.storage.Library
import ru.dram.tabel.nativeapp.storage.SavedRow
import ru.dram.tabel.nativeapp.storage.TabelDatabase
import ru.dram.tabel.nativeapp.storage.capture
import ru.dram.tabel.nativeapp.storage.size
import java.io.ByteArrayOutputStream
import kotlin.random.Random

class ReleaseTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private fun fresh() = Room.inMemoryDatabaseBuilder(context, TabelDatabase::class.java).build()
    private val db = fresh()
    private val target = fresh()

    @After
    fun close() {
        db.close()
        target.close()
    }

    @Test
    fun protectedExportRequiresAccessAndRestoresLock() = runBlocking {
        val library = Library(db)
        val root = library.createFolder("Папка")
        val nested = library.createFolder("Уровень", root)
        library.createSheet("Тест", nested)
        FolderProtection(db, root, context.uptime()).enable("Защита 123", false)
        assertEquals(setOf(nested), hiddenFolders(db.catalogRows().tree(), setOf(root)))
        val out = ByteArrayOutputStream()
        assertTrue(runCatching { Transfer(context, db).export(out, "") }.isFailure)
        assertEquals(0, out.size())
        Transfer(context, db, setOf(root)).export(out, "1234567890")
        assertTrue(Transfer(context, target).restore(out.toByteArray().inputStream(), "1234567890"))
        val protection = FolderProtection(target, target.locks().ids().single(), context.uptime())
        assertEquals(Verdict.Denied, protection.verify("wrong"))
        assertEquals(Verdict.Granted, protection.verify("Защита 123"))
    }

    @Test
    fun tablePinSurvivesTransferWithoutAppLock() = runBlocking {
        val id = Library(db).createSheet("Тест", null)
        FolderProtection(db, 0, context.uptime()).enable("1478", false, Kind.Pattern)
        FolderProtection(db, -id, context.uptime()).enable("0123", false, Kind.ShortPin)
        val out = ByteArrayOutputStream()
        assertTrue(runCatching { Transfer(context, db).export(out, "") }.isFailure)
        assertEquals(0, out.size())
        Transfer(context, db, setOf(-id)).export(out, "1234567890")
        assertTrue(Transfer(context, target).restore(out.toByteArray().inputStream(), "1234567890"))
        val protection = FolderProtection(target, -target.versions().sheets().single().id, context.uptime())
        assertEquals(Kind.ShortPin, protection.state().kind)
        assertEquals(Verdict.Granted, protection.verify("0123"))
        assertEquals(false, FolderProtection(target, 0, context.uptime()).state().enabled)
    }

    @Test
    fun streamLargeArchiveAndReadSnapshotAcrossWindows() = runBlocking {
        val rng = Random(5)
        val rows = List(5000) {
            val name = CharArray(200) { rng.nextInt(0x410, 0x450).toChar() }.concatToString()
            SavedRow(name, Counts(four = it), null)
        }
        Importer(context, db).load(List(3) { Group("Группа", rows) }, null)
        val sheet = db.versions().sheets().first().id
        db.withTransaction { db.capture(sheet) }
        val stamp = db.versions().list(sheet).single()
        assertEquals(rows, db.versions().page(stamp.id, sheet).rows)
        val out = ByteArrayOutputStream()
        Transfer(context, db).export(out, "")
        assertTrue(out.size() > LIMIT)
        assertTrue(Transfer(context, target).restore(out.toByteArray().inputStream(), ""))
        assertEquals(15000, target.versions().sheets().sumOf { target.catalogRows().size(it.id) })
    }
}
