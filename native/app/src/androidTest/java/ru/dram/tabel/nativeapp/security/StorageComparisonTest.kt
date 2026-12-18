package ru.dram.tabel.nativeapp.security

import android.os.Debug
import android.util.Log
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test
import ru.dram.tabel.nativeapp.storage.SecureDatabase
import ru.dram.tabel.nativeapp.storage.TabelDatabase
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec
import kotlin.system.measureTimeMillis

class StorageComparisonTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val key = SecretKeySpec(randomBytes(32), "AES")

    @Test
    fun compareOneThousandWrites() {
        for (encrypted in listOf(false, true)) {
            val name = "bench-${UUID.randomUUID()}"
            val file = if (encrypted) "$name.vault" else name
            val start = System.nanoTime()
            val db = if (encrypted) {
                SecureDatabase(context, name).open()
            } else {
                Room.databaseBuilder(context, TabelDatabase::class.java, name)
                    .setJournalMode(RoomDatabase.JournalMode.TRUNCATE).build()
            }
            try {
                val sqlite = db.openHelper.writableDatabase
                val openMs = (System.nanoTime() - start) / 1_000_000
                sqlite.execSQL("CREATE TABLE bench(id INTEGER PRIMARY KEY, entry BLOB NOT NULL)")
                val before = context.getDatabasePath(file).length()
                val writeMs = measureTimeMillis { fill(sqlite, encrypted) }
                val bytes = context.getDatabasePath(file).length() - before
                val pss = Debug.getPss()
                Log.i("TabelBench", "cipher=$encrypted openMs=$openMs writeMs=$writeMs bytes=$bytes pssKiB=$pss")
            } finally {
                db.close()
                context.deleteDatabase(file)
                context.noBackupFilesDir.resolve("$file.key").delete()
                DeviceKeys("tabel.database.$file").delete()
            }
        }
    }

    private fun fill(db: SupportSQLiteDatabase, encrypted: Boolean) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val data = randomBytes(128)
        db.beginTransaction()
        try {
            db.compileStatement("INSERT INTO bench(entry) VALUES(?)").use { insert ->
                repeat(1000) {
                    val bytes = if (encrypted) {
                        data
                    } else {
                        cipher.init(Cipher.ENCRYPT_MODE, key)
                        cipher.updateAAD(it.toString().toByteArray())
                        cipher.iv + cipher.doFinal(data)
                    }
                    insert.bindBlob(1, bytes)
                    insert.executeInsert()
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }
}
