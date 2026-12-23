package ru.dram.tabel.nativeapp.security

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.dram.tabel.nativeapp.storage.Counts
import ru.dram.tabel.nativeapp.storage.Folder
import ru.dram.tabel.nativeapp.storage.GradeStore
import ru.dram.tabel.nativeapp.storage.SecureDatabase
import ru.dram.tabel.nativeapp.storage.TabelDatabase
import ru.dram.tabel.nativeapp.storage.samplePlayer
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

class SecurityTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "security-${UUID.randomUUID()}.db"
    private val target = context.getDatabasePath("$name.vault")
    private val envelope = File(context.noBackupFilesDir, "$name.vault.key")
    private val keys = DeviceKeys("tabel.database.$name.vault")

    @After
    fun cleanup() {
        context.deleteDatabase(name)
        context.deleteDatabase("$name.vault")
        context.deleteDatabase("$name.vault.partial")
        envelope.delete()
        keys.delete()
    }

    private fun open() = SecureDatabase(context, name).open()

    @Test
    fun migrateAndReopenEncryptedDatabase() = runBlocking {
        val plain = Room.databaseBuilder(context, TabelDatabase::class.java, name).build()
        val old = plain.samplePlayer()
        val changed = GradeStore(plain).save(old, Counts(four = 7))
        plain.close()
        val vault = open()
        assertFalse(context.getDatabasePath(name).exists())
        assertEquals(changed, vault.samplePlayer())
        assertEquals(old.counts, vault.journal().latest(old.participantId)?.counts)
        vault.verifyIntegrity()
        vault.close()
        val contents = target.readBytes().decodeToString()
        assertFalse(contents.startsWith("SQLite format"))
        assertFalse(contents.contains("Тестовая таблица"))
        val again = open()
        assertEquals(changed, again.samplePlayer())
        again.close()
    }

    @Test
    fun damagedDatabaseIsNeverReplaced() {
        open().close()
        val damaged = target.readBytes()
        damaged[64] = (damaged[64].toInt() xor 1).toByte()
        target.writeBytes(damaged)
        assertTrue(runCatching { open() }.isFailure)
        assertArrayEquals(damaged, target.readBytes())
    }

    @Test
    fun missingDeviceKeyDoesNotResetTheDatabase() = runBlocking {
        val db = open()
        db.samplePlayer()
        db.close()
        val before = target.readBytes()
        assertTrue(keys.present())
        keys.delete()
        assertFalse(keys.present())
        assertTrue(runCatching { open() }.isFailure)
        assertArrayEquals(before, target.readBytes())
    }

    @Test
    fun changeKeepsRecoveryAndRequiresVerification() = runBlocking {
        val db = open()
        val protection = FolderProtection(db, 0)
        val code = protection.enable("0123", false, Kind.ShortPin)
        assertTrue(runCatching { protection.replace("01234", Kind.Pin) }.isFailure)
        assertEquals(Verdict.Granted, protection.verify("0123", change = Update.Password))
        protection.replace("01234", Kind.Pin)
        assertEquals(5, protection.state().digits)
        assertEquals(Verdict.Denied, protection.verify("0123"))
        assertEquals(Verdict.Granted, protection.verify("01234", change = Update.Face))
        assertTrue(protection.state().face)
        assertEquals(Verdict.Granted, protection.verify("01234", change = Update.Off))
        assertFalse(protection.state().face)
        assertEquals(Verdict.Granted, protection.verify(code, remove = true, recovery = true))
        db.close()
    }

    @Test
    fun recoveryAndRetryDelaySurviveReopen() = runBlocking {
        val db = open()
        val id = db.library().add(Folder("Класс"))
        val lock = FolderProtection(db, id)
        val password = UUID.randomUUID().toString()
        val code = lock.enable(password, false)
        assertEquals(Verdict.Granted, lock.verify(password))
        assertEquals(Verdict.Granted, lock.verify(code, remove = true, recovery = true))
        assertFalse(lock.state().enabled)
        lock.enable(password, false)
        assertEquals(Verdict.Denied, lock.verify(code, remove = true, recovery = true))
        repeat(3) { assertEquals(Verdict.Denied, lock.verify("incorrect")) }
        assertEquals(Verdict.Delayed, lock.verify("incorrect"))
        db.close()
        val reopened = open()
        assertEquals(Verdict.Delayed, FolderProtection(reopened, id).verify(password))
        reopened.close()
    }

    @Test
    fun rejectCorruptedOrSwappedPhotosAndExpireStaging() {
        val photos = PrivateFiles(context)
        val bytes = randomBytes(512)
        val id = photos.put(bytes)
        val other = photos.put(bytes)
        val a = File(context.noBackupFilesDir, "photos/$id")
        val b = File(context.noBackupFilesDir, "photos/$other")
        assertArrayEquals(bytes, photos.read(id))
        assertFalse(a.readBytes().contentEquals(b.readBytes()))
        a.writeBytes(b.readBytes())
        assertTrue(runCatching { photos.read(id) }.isFailure)
        val damaged = b.readBytes()
        damaged[damaged.lastIndex] = (damaged.last().toInt() xor 1).toByte()
        b.writeBytes(damaged)
        assertTrue(runCatching { photos.read(other) }.isFailure)
        photos.remove(id)
        photos.remove(other)
        val staging = PrivateFiles(context, temporary = true)
        val temp = staging.put(bytes)
        staging.cleanup(System.currentTimeMillis() + TimeUnit.DAYS.toMillis(2))
        assertFalse(File(context.cacheDir, "outbox/$temp").exists())
    }
}
