package ru.dram.tabel.nativeapp

import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.ViewModelProvider
import androidx.room.withTransaction
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import ru.dram.tabel.nativeapp.security.FolderProtection
import ru.dram.tabel.nativeapp.security.Kind
import ru.dram.tabel.nativeapp.security.LockState
import ru.dram.tabel.nativeapp.security.uptime
import ru.dram.tabel.nativeapp.storage.Folder
import ru.dram.tabel.nativeapp.storage.Library
import ru.dram.tabel.nativeapp.storage.Selection
import ru.dram.tabel.nativeapp.storage.TabelDatabase
import ru.dram.tabel.nativeapp.storage.capture
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.CountDownLatch
import kotlin.concurrent.thread

/** A bottom sheet that grows on the last frame of its opening stays below the screen edge, so it must open loaded. */
class PanelTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private val db by lazy { TabelDatabase.get(compose.activity) }

    private val close = hasContentDescription("Закрыть")

    private fun exists(node: SemanticsMatcher) = compose.onAllNodes(node).fetchSemanticsNodes().isNotEmpty()

    private fun erase(items: Selection) = runBlocking {
        Library(db).trash(items)
        db.catalogRows().eraseFolders(items.folders.toList())
        db.catalogRows().eraseSheets(items.sheets.toList())
    }

    /** Keeps the database busy, so the panel cannot load, and checks that it does not open empty meanwhile. */
    private fun opensWith(content: SemanticsMatcher, panel: @Composable () -> Unit) {
        var shown by mutableStateOf(false)
        compose.runOnUiThread { compose.activity.setContent { if (shown) panel() } }
        compose.waitForIdle()
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val blocker = thread {
            runBlocking {
                db.withTransaction {
                    started.countDown()
                    release.await()
                }
            }
        }
        try {
            started.await()
            shown = true
            compose.waitForIdle()
            compose.mainClock.advanceTimeBy(1_000)
            compose.waitForIdle()
            assertFalse("The panel has opened before its content", exists(close))
        } finally {
            release.countDown()
            blocker.join()
        }
        compose.waitUntil(30_000) { exists(close) && exists(content) }
    }

    @Test
    fun passwordMenuOpensLoaded() {
        val id = runBlocking {
            Library(db).createFolder("Panel", null).also {
                FolderProtection(db, it, compose.activity.uptime()).enable("test-only", false)
            }
        }
        val item = Challenge(runBlocking { checkNotNull(db.library().folder(id)) }, GateAction.Manage)
        try {
            opensWith(hasText("Снять пароль")) {
                LockSheet(compose.activity, item, {}) {}
            }
        } finally {
            erase(Selection(setOf(id), emptySet()))
        }
    }

    @Test
    fun historyOpensLoaded() {
        val sheet = runBlocking { checkNotNull(db.library().sheet(Library(db).createSheet("Panel", null))) }
        val stamp = runBlocking {
            db.withTransaction {
                db.capture(sheet.id)
                db.versions().list(sheet.id).single()
            }
        }
        val date = SimpleDateFormat("dd.MM.yyyy", Locale.getDefault()).format(stamp.time)
        val model = ViewModelProvider(compose.activity)[CatalogModel::class.java]
        try {
            opensWith(hasText(date, substring = true)) { Versions(model, sheet, {}) {} }
        } finally {
            erase(Selection(emptySet(), setOf(sheet.id)))
        }
    }

    @Test
    fun patternIsSentOnceItIsDrawn() {
        val form = Credentials(Challenge(Folder("Приложение"), GateAction.Resume))
        form.lock = LockState(true, kind = Kind.Pattern)
        form.reset(Kind.Pattern)
        val sent = mutableListOf<String>()
        compose.runOnUiThread {
            compose.activity.setContent { Login(compose.activity, form, {}, {}) { sent += form.input } }
        }
        val pad = compose.onNode(hasContentDescription("Графический ключ", substring = true))
        fun draw(vararg points: Int) = pad.performTouchInput {
            fun at(point: Int) = Offset((point % 3 + .5f) * width / 3, (point / 3 + .5f) * height / 3)
            down(at(points.first()))
            points.drop(1).forEach { moveTo(at(it)) }
            up()
        }
        draw(0, 1, 2)
        compose.runOnIdle { assertEquals(emptyList<String>(), sent) }
        draw(0, 1, 2, 5)
        compose.runOnIdle { assertEquals(listOf("1236"), sent) }
        assertFalse(exists(hasText("Войти")))
    }
}
