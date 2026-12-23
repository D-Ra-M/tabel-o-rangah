package ru.dram.tabel.nativeapp.storage

import android.database.sqlite.SQLiteException
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.room.withTransaction
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.util.UUID
import java.util.concurrent.TimeUnit

class DatabaseTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val filename = "test-${UUID.randomUUID()}.db"

    @get:Rule
    val migrations = MigrationTestHelper(instrumentation, TabelDatabase::class.java)

    @After
    fun cleanup() {
        context.deleteDatabase(filename)
    }

    private suspend fun withDatabase(block: suspend (TabelDatabase) -> Unit) {
        val database = Room.databaseBuilder(context, TabelDatabase::class.java, filename).build()
        try {
            block(database)
        } finally {
            database.close()
        }
    }

    @Test
    fun upgradeFromVideo11PreservesRowsLocksAndDrafts() = runBlocking {
        migrations.createDatabase(filename, 4).use {
            it.execSQL("INSERT INTO sheets(id,name,createdAt,updatedAt,position) VALUES(1,'A',1,2,0)")
            it.execSQL("INSERT INTO participants(id,sheetId,name,position) VALUES(2,1,'B',0)")
            it.execSQL("INSERT INTO grades VALUES(2,0,9,0,1,0,0,0,0)")
            it.execSQL("INSERT INTO extra_locks VALUES(-1,'marker')")
            it.execSQL(
                "INSERT INTO drafts(participantId,baseRevision,five,four,three,two,one,late,absent) " +
                    "VALUES(2,0,7,0,0,0,0,0,0)"
            )
        }
        withDatabase { db ->
            db.withTransaction {
                assertTrue(db.pendingSettings().list().isEmpty())
                assertEquals("marker", db.locks().extra(-1))
                assertEquals(9, db.rows().grades(2).counts.five)
                assertEquals(7, db.journal().pending(2)?.counts?.five)
            }
            db.verifyIntegrity()
        }
    }

    @Test
    fun migrateWithoutLosingGrades() = runBlocking {
        migrations.createDatabase(filename, 1).use {
            it.execSQL("INSERT INTO sheets(id,name,createdAt,updatedAt,position) VALUES(1,'A',1,2,0)")
            it.execSQL("INSERT INTO participants(id,sheetId,name,position) VALUES(2,1,'B',0)")
            it.execSQL("INSERT INTO grades VALUES(2,0,9,0,1,0,0,0,0)")
        }
        withDatabase { db ->
            val old = GradeStore(db).recover(2)
            assertEquals(Counts(five = 9, three = 1), old.counts)
            GradeStore(db).save(old, Counts(one = 1))
            assertEquals(old.counts, db.journal().latest(2)?.counts)
            db.verifyIntegrity()
        }
    }

    @Test
    fun rejectedWritePreservesDraftAndPreviousGrades() = runBlocking {
        val wanted = Counts(five = 5, late = 2)
        withDatabase { db ->
            val store = GradeStore(db)
            val player = store.openExample().player
            val sql = db.openHelper.writableDatabase
            sql.execSQL(
                "CREATE TRIGGER reject_update BEFORE UPDATE ON grades " +
                    "BEGIN SELECT RAISE(ABORT, 'write interrupted'); END",
            )
            val error = runCatching { store.save(player, wanted) }.exceptionOrNull()
            assertTrue(error is SQLiteException)
            assertEquals(player, db.rows().grades(player.participantId))
            assertNull(db.journal().latest(player.participantId))
            assertEquals(wanted, db.journal().pending(player.participantId)?.counts)
            sql.execSQL("DROP TRIGGER reject_update")
        }
        withDatabase { db ->
            val current = GradeStore(db).openExample().player
            assertEquals(wanted, current.counts)
            assertEquals(1L, current.revision)
            assertEquals(current, GradeStore(db).recover(current.participantId))
            assertNull(db.journal().pending(current.participantId))
            db.verifyIntegrity()
        }
    }

    @Test
    fun concurrentWritersCannotOverwriteTheSameRevision() = runBlocking {
        withDatabase { db ->
            val store = GradeStore(db)
            val player = store.openExample().player
            val results = (1..2).map { value ->
                async { runCatching { store.save(player, Counts(four = value)) } }
            }.awaitAll()
            val winner = results.single { it.isSuccess }.getOrThrow()
            assertEquals(winner, store.recover(player.participantId))
            assertEquals(1L, winner.revision)
            db.verifyIntegrity()
        }
    }

    @Test
    fun treeMovesAreAtomicAndCyclesFail() = runBlocking {
        withDatabase { db ->
            val catalog = Library(db)
            val root = catalog.createFolder("A")
            val child = catalog.createFolder("B", root)
            val target = catalog.createFolder("C")
            val sheet = catalog.createSheet("S", root)
            val group = Selection(setOf(root))
            assertTrue(runCatching { catalog.move(group, child) }.isFailure)
            val invalid = Selection(setOf(child), setOf(sheet, -1L))
            assertTrue(runCatching { catalog.move(invalid, target) }.isFailure)
            assertEquals(root, db.library().folder(child)?.parentId)
            assertEquals(root, db.library().sheet(sheet)?.folderId)
            catalog.move(Selection(setOf(child), setOf(sheet)), target)
            assertEquals(target, db.library().folder(child)?.parentId)
            assertEquals(target, db.library().sheet(sheet)?.folderId)
            db.verifyIntegrity()
        }
    }

    @Test
    fun automaticExpiryIncludesProtectedDescendantsOfOldTrash() = runBlocking {
        withDatabase { db ->
            val catalog = Library(db)
            val root = catalog.createFolder("Школа")
            val child = catalog.createFolder("Класс", root)
            val sheet = catalog.createSheet("Оценки", child)
            db.withTransaction {
                db.locks().add(FolderLock(child, "marker"))
                db.locks().insertExtra(ExtraLock(-sheet, "marker"))
            }
            catalog.trash(Selection(setOf(root)), 1)
            val deadline = TimeUnit.DAYS.toMillis(30) + 1
            catalog.cleanup(deadline - 1)
            assertEquals(child, db.library().sheet(sheet)?.folderId)
            catalog.cleanup(deadline)
            assertNull(db.library().folder(root))
            assertNull(db.library().folder(child))
            assertNull(db.library().sheet(sheet))
            db.verifyIntegrity()
        }
    }

    @Test
    fun trashRestoreAndCascade() = runBlocking {
        withDatabase { db ->
            val catalog = Library(db)
            val parent = catalog.createFolder("A")
            val ids = (1..100).map { catalog.createSheet("S$it", parent) }.toSet()
            val row = catalog.addParticipant(ids.first(), "P", 0)
            db.withTransaction { db.rows().add(Photo(row, "sample")) }
            val group = Selection(sheets = ids)
            catalog.trash(group, 1)
            assertTrue(db.library().sheets(parent).isEmpty())
            catalog.restore(group)
            assertEquals(ids, db.library().sheets(parent).map { it.id }.toSet())
            catalog.trash(Selection(setOf(parent)), 1)
            catalog.cleanup(TimeUnit.DAYS.toMillis(30))
            assertEquals("sample", db.rows().photo(row)?.fileKey)
            catalog.cleanup(TimeUnit.DAYS.toMillis(30) + 1)
            assertNull(db.library().sheet(ids.first()))
            assertNull(db.rows().photo(row))
            db.verifyIntegrity()
        }
    }

    @Test
    fun previewOrdersByPointsAndKeepsTiesStable() = runBlocking {
        withDatabase { db ->
            val library = Library(db)
            val sheet = library.createSheet("Test")
            val scores = listOf(Counts(late = 1), Counts(five = 1), Counts(four = 2), Counts(three = 2))
            scores.forEachIndexed { index, counts ->
                library.addParticipant(sheet, "Row $index", index.toLong(), counts)
            }
            val catalog = db.catalogRows()
            assertEquals(4, catalog.size(sheet))
            assertEquals(listOf("Row 2", "Row 1", "Row 3"), catalog.leaders(sheet).map { it.name })
            assertEquals(4, catalog.sizes(listOf(sheet)).single().total)
            assertEquals("Row 0", catalog.leaders(sheet, f = 20).first().name)
        }
    }

    @Test
    fun moveRestoreAndPurgeMixedSelection() = runBlocking {
        withDatabase { db ->
            val library = Library(db)
            val folder = library.createFolder("Parent")
            val child = library.createFolder("Child")
            val sheet = library.createSheet("Table")
            val items = Selection(setOf(child), setOf(sheet))
            library.move(items, folder)
            library.trash(items)
            assertEquals(sheet, db.catalogRows().bin().single().id)
            library.restore(items)
            assertEquals(folder, db.library().sheet(sheet)?.folderId)
            assertEquals(folder, db.library().folder(child)?.parentId)
            library.trash(items)
            db.catalogRows().eraseFolders(listOf(child, folder))
            db.catalogRows().eraseSheets(listOf(sheet))
            assertNull(db.library().sheet(sheet))
            assertNull(db.library().folder(child))
            assertEquals(folder, db.library().folder(folder)?.id)
        }
    }

    @Test
    fun restoringSheetWithoutDeletedAncestorMakesItReachable() = runBlocking {
        withDatabase { db ->
            val library = Library(db)
            val root = library.createFolder("Parent")
            val nested = library.createFolder("Child", root)
            val sheet = library.createSheet("Table", nested)
            val selection = Selection(sheets = setOf(sheet))
            library.trash(selection)
            library.trash(Selection(folders = setOf(root)))
            library.restore(selection)
            assertEquals(sheet, db.library().sheets(null).single().id)
        }
    }
}
