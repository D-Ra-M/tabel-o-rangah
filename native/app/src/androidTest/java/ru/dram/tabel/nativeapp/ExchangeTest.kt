package ru.dram.tabel.nativeapp

import android.content.Intent
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.dram.tabel.nativeapp.security.FolderProtection
import ru.dram.tabel.nativeapp.security.Verdict
import ru.dram.tabel.nativeapp.security.uptime
import ru.dram.tabel.nativeapp.storage.Counts
import ru.dram.tabel.nativeapp.storage.Draft
import ru.dram.tabel.nativeapp.storage.Folder
import ru.dram.tabel.nativeapp.storage.SavedRow
import ru.dram.tabel.nativeapp.storage.TabelDatabase
import ru.dram.tabel.nativeapp.storage.capture
import ru.dram.tabel.nativeapp.storage.size
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ExchangeTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private fun database() = Room.inMemoryDatabaseBuilder(context, TabelDatabase::class.java).build()
    private suspend fun withStore(block: suspend (TabelDatabase) -> Unit) {
        val db = database()
        try {
            block(db)
        } finally {
            db.close()
        }
    }
    private val group = Group("Группа", listOf(SavedRow("А", Counts(five = 2, absent = 1), null)))

    @Test
    fun transferAndRollback() = runBlocking {
        withStore { db ->
            val parent = db.withTransaction { db.library().add(Folder("Корень")) }
            val groups = listOf(group, group.copy(title = ""))
            assertTrue(runCatching { Importer(context, db).load(groups, parent) }.isFailure)
            assertTrue(db.versions().sheets().isEmpty())
            Importer(context, db).load(listOf(group), parent)
            for (password in listOf("", "1234567890")) {
                val archive = ByteArrayOutputStream()
                Transfer(context, db).export(archive, password)
                val data = archive.toByteArray()
                withStore { target ->
                    val transfer = Transfer(context, target)
                    assertTrue(runCatching { transfer.restore(data.copyOf(data.size - 1).inputStream(), password) }.isFailure)
                    assertTrue(runCatching { transfer.restore(data.inputStream(), "wrong secret") }.isFailure)
                    assertTrue(transfer.restore(data.inputStream(), password))
                    assertTrue(runCatching { transfer.restore(data.inputStream(), password) }.isFailure)
                    val id = target.catalogRows().tree().single().id
                    val sheet = target.library().sheets(id).single()
                    assertEquals(group.people.single().counts, target.catalogRows().entries(sheet.id, -1).single().grades.counts)
                }
            }
        }
    }

    @Test
    fun largeTablesAndConflictingDraftRestoreTogether() = runBlocking {
        withStore { db ->
            val groups = listOf(9999, 10000, 10001).map { count ->
                Group("Таблица $count", List(count) { SavedRow("Участник $it", Counts(five = it % 10), null) })
            }
            Importer(context, db).load(groups, null)
            val sheet = db.versions().sheets().last()
            db.withTransaction {
                val row = db.catalogRows().entries(sheet.id, 1).first()
                db.journal().stage(Draft(row.grades.participantId, 99, Counts(five = 7)))
            }
            val bytes = ByteArrayOutputStream()
            Transfer(context, db).export(bytes, "")
            withStore { target ->
                assertTrue(Transfer(context, target).restore(bytes.toByteArray().inputStream(), ""))
                val sheets = target.versions().sheets()
                assertEquals(4, sheets.size)
                groups.forEachIndexed { index, group ->
                    val id = sheets[index].id
                    assertEquals(group.people.size, target.catalogRows().size(id))
                    val last = target.journal().page(id, 1, group.people.lastIndex).single()
                    assertEquals(group.people.last().name, last.name)
                    assertEquals(group.people.last().counts, last.grades.counts)
                }
                assertEquals("Таблица 10001 (Черновик)", sheets.last().name)
                assertEquals(0, target.catalogRows().entries(sheets[2].id, 1).single().grades.counts.five)
                assertEquals(7, target.catalogRows().entries(sheets.last().id, 1).single().grades.counts.five)
            }
        }
    }

    @Test
    fun shareBothAndRecover() = runBlocking {
        withStore { db ->
            Importer(context, db).load(listOf(group, group), null)
            val tables = db.versions().sheets()
            val intent = context.sendTables(db, tables, false)
            assertEquals(Intent.ACTION_SEND_MULTIPLE, intent.action)
            val clip = checkNotNull(intent.clipData)
            assertEquals(2, clip.itemCount)
            assertEquals(tables.first().name + ".json", clip.getItemAt(0).uri.lastPathSegment)
            assertTrue(clip.getItemAt(0).uri.lastPathSegment != clip.getItemAt(1).uri.lastPathSegment)
            repeat(2) { assertEquals(group.people, context.groups(clip.getItemAt(it).uri).single().people) }
            val id = tables.first().id
            val weights = listOf(9, 8, 7, 6, 5, 4, 3)
            db.withTransaction { db.capture(id, weights) }
            val stamp = db.versions().list(id).single()
            assertEquals(group.people, db.versions().page(stamp.id, id).rows)
            assertEquals(weights, db.versions().page(stamp.id, id).weights)
        }
    }

    @Test
    fun copyFromHistoryKeepsThePassword() = runBlocking {
        withStore { db ->
            val importer = Importer(context, db)
            importer.load(listOf(group), null)
            val source = db.versions().sheets().single().id
            FolderProtection(db, -source, context.uptime()).enable("secret", false)
            importer.load(listOf(group), null, protect = source)
            val copy = db.versions().sheets().last().id
            assertTrue(copy != source)
            val lock = FolderProtection(db, -copy, context.uptime())
            assertTrue(lock.state().enabled)
            assertEquals(Verdict.Granted, lock.verify("secret", remove = true))
            // Each table has its own lock.
            assertTrue(FolderProtection(db, -source, context.uptime()).state().enabled)
        }
    }

    @Test
    fun jsonAboveLegacySize() {
        val data = """{"rows":[]}""".padEnd(LIMIT + 1).toByteArray()
        assertTrue(parseDocument(data, data.size).group("Тест").people.isEmpty())
        assertTrue(runCatching { parseDocument(data, data.size - 1) }.isFailure)
    }

    @Test
    fun excelAndInvalidJson() {
        val buffer = ByteArrayOutputStream()
        ZipOutputStream(buffer).use { zip ->
            fun part(path: String, xml: String) {
                zip.putNextEntry(ZipEntry("xl/" + path))
                zip.write(xml.toByteArray())
                zip.closeEntry()
            }
            part("workbook.xml", """<workbook><sheet id="s" name="Лист"/></workbook>""")
            part("_rels/workbook.xml.rels", """<Relationships><Relationship Id="s" Target="a.xml"/></Relationships>""")
            val header = """<c r="A1"><v>Имя</v></c><c r="B1"><v>5</v></c><c r="D1"><v>3</v></c>"""
            val person = """<c r="A2" t="inlineStr"><is><r><t>Анна </t></r><r><t>Петрова</t></r></is></c>""" +
                """<c r="B2"><v>2</v></c><c r="D2"><v>8</v></c>"""
            part("a.xml", "<worksheet>" + header + person + "</worksheet>")
        }
        val person = workbook(buffer.toByteArray()).single().people.single()
        assertEquals("Анна Петрова", person.name)
        val scores = person.counts
        assertEquals(Counts(five = 2, three = 8), scores)
        val invalid = """{"rows":[{"name":"А","grades":{"5":-1}}]}"""
        assertTrue(runCatching { parseDocument(invalid.toByteArray()).group("Тест") }.isFailure)
    }
}
