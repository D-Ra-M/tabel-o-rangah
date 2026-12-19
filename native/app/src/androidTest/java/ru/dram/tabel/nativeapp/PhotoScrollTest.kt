package ru.dram.tabel.nativeapp

import android.graphics.Bitmap
import android.os.Debug
import android.util.Log
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToIndex
import androidx.lifecycle.ViewModelProvider
import androidx.room.withTransaction
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import ru.dram.tabel.nativeapp.security.PrivateFiles
import ru.dram.tabel.nativeapp.storage.Counts
import ru.dram.tabel.nativeapp.storage.Grades
import ru.dram.tabel.nativeapp.storage.Library
import ru.dram.tabel.nativeapp.storage.Participant
import ru.dram.tabel.nativeapp.storage.Photo
import ru.dram.tabel.nativeapp.storage.Selection
import ru.dram.tabel.nativeapp.storage.Sheet
import ru.dram.tabel.nativeapp.storage.TabelDatabase
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

private const val THUMB_BYTES = 100 * 80 * 4

class PhotoScrollTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun scrollEncryptedPortraitsAndCheckCleanup() {
        compose.waitUntil(30_000) {
            compose.onAllNodes(hasText("Создать")).fetchSemanticsNodes().isNotEmpty()
        }
        val model = compose.runOnIdle { ViewModelProvider(compose.activity)[CatalogModel::class.java] }
        compose.waitUntil(30_000) { !model.busy }
        val context = compose.activity.applicationContext
        val files = PrivateFiles(context)
        val db = TabelDatabase.get(context)
        val ids = portraits(files)
        val sheet = runBlocking { populate(db, ids) }
        compose.runOnIdle { model.show(sheet) }
        compose.waitUntil(30_000) { model.directory.editor != null }
        val cache = checkNotNull(model.directory.editor).thumbnails
        scroll(ids, cache)
        compose.runOnIdle { cache.onTrimMemory(20) }
        assertEquals(0, cache.bytes)
        compose.runOnIdle { model.open(null) }
        compose.waitUntil(30_000) { !model.busy }
        val orphan = files.put(byteArrayOf(1))
        runBlocking {
            Library(db).trash(Selection(sheets = setOf(sheet.id)))
            collectPhotos(context, db)
            assertTrue(ids.all { File(context.noBackupFilesDir, "photos/$it").exists() })
            assertTrue(!File(context.noBackupFilesDir, "photos/$orphan").exists())
            db.catalogRows().eraseSheets(listOf(sheet.id))
            collectPhotos(context, db)
            assertTrue(ids.none { File(context.noBackupFilesDir, "photos/$it").exists() })
        }
    }

    private fun scroll(ids: List<UUID>, cache: Thumbnails) {
        val list = compose.onNodeWithTag("participants")
        repeat(6) { pass ->
            val indices = ids.indices step 2
            for (index in if (pass % 2 == 0) indices else indices.reversed()) {
                list.performScrollToIndex(index)
                compose.waitUntil(10_000) { cache.cached(ids[index].toString()) != null }
                assertTrue(cache.bytes <= cache.limit)
            }
            if (cache.limit < ids.size * THUMB_BYTES) {
                val distant = if (pass % 2 == 0) ids.first() else ids[ids.lastIndex - 1]
                assertTrue(cache.cached(distant.toString()) == null)
            }
            val rss = File("/proc/self/status").useLines { lines -> lines.first { it.startsWith("VmRSS:") } }
            Log.i("TabelBench", "pass=$pass cache=${cache.bytes} limit=${cache.limit} pssKiB=${Debug.getPss()} $rss")
        }
    }

    private fun portraits(files: PrivateFiles): List<UUID> {
        val source = Bitmap.createBitmap(400, 320, Bitmap.Config.ARGB_8888)
        return List(300) {
            source.eraseColor(android.graphics.Color.rgb(it, 128, 128))
            val output = ByteArrayOutputStream()
            source.compress(Bitmap.CompressFormat.JPEG, 85, output)
            files.put(output.toByteArray())
        }
    }

    private suspend fun populate(db: TabelDatabase, ids: List<UUID>) = db.withTransaction {
        val id = db.library().add(Sheet("Photo test"))
        ids.forEachIndexed { index, file ->
            val row = db.rows().add(Participant(id, "Test $index", index.toLong()))
            db.rows().add(Grades(row, Counts()))
            db.rows().add(Photo(row, file.toString()))
        }
        checkNotNull(db.library().sheet(id))
    }
}
