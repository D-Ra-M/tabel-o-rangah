package ru.dram.tabel.nativeapp.storage

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import net.zetetic.database.DatabaseErrorHandler
import net.zetetic.database.sqlcipher.SQLiteDatabase
import net.zetetic.database.sqlcipher.SQLiteOpenHelper
import ru.dram.tabel.nativeapp.security.DeviceKeys
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Only called from a worker thread. Never replace a database when its key is unavailable. */
internal class SecureDatabase(private val context: Context, private val legacy: String) {
    private val name = "$legacy.vault"
    private val target = context.getDatabasePath(name)
    private val original = context.getDatabasePath(legacy)
    private val keys = DeviceKeys("tabel.database.$name")

    fun open(): TabelDatabase {
        System.loadLibrary("sqlcipher")
        val key = keys.databaseKey(File(context.noBackupFilesDir, "$name.key"), target.exists())
        try {
            if (original.exists() && !target.exists()) migrate(key)
            val db = encrypted(name, key)
            var ready = false
            try {
                val sqlite = db.openHelper.writableDatabase
                if (original.exists()) {
                    verify(sqlite)
                    check(context.deleteDatabase(legacy))
                }
                ready = true
                return db
            } finally {
                if (!ready) db.close()
            }
        } finally {
            key.fill(0)
        }
    }

    private fun encrypted(file: String, key: ByteArray) =
        Room.databaseBuilder(context, TabelDatabase::class.java, file)
            .openHelperFactory(VaultFactory(key.copyOf()))
            .setJournalMode(RoomDatabase.JournalMode.TRUNCATE)
            .build()

    private fun migrate(key: ByteArray) {
        val temp = "$name.partial"
        context.deleteDatabase(temp)
        val staging = encrypted(temp, key)
        try {
            val sqlite = staging.openHelper.writableDatabase
            sqlite.execSQL("ATTACH DATABASE ? AS legacy KEY ''", arrayOf(original.path))
            check(
                sqlite.query(
                    "PRAGMA legacy.user_version"
                ).use { it.moveToFirst() && it.getInt(0) in 2..CURRENT_SCHEMA }
            )
            copyTables(sqlite)
            sqlite.execSQL("DETACH DATABASE legacy")
            verify(sqlite)
        } finally {
            staging.close()
        }
        Files.move(context.getDatabasePath(temp).toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE)
    }

    private fun copyTables(db: SupportSQLiteDatabase) {
        db.beginTransaction()
        try {
            db.execSQL("PRAGMA defer_foreign_keys=ON")
            val version = db.query("PRAGMA legacy.user_version").use {
                check(it.moveToFirst())
                it.getInt(0)
            }
            val tables = TABLES.toMutableList()
            if (version >= SNAPSHOT_SCHEMA) tables.add("Snapshot")
            if (version >= LOCK_SCHEMA) tables.add("extra_locks")
            if (version >= SETTINGS_SCHEMA) tables.add("PendingSetting")
            for (table in tables) {
                db.execSQL("INSERT INTO main.$table SELECT * FROM legacy.$table")
                db.query("SELECT * FROM legacy.$table EXCEPT SELECT * FROM main.$table LIMIT 1").use {
                    check(!it.moveToFirst())
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun verify(db: SupportSQLiteDatabase) {
        db.query("PRAGMA integrity_check").use { check(it.moveToFirst() && it.getString(0) == "ok") }
        db.query("PRAGMA foreign_key_check").use { check(!it.moveToFirst()) }
    }

    private companion object {
        const val CURRENT_SCHEMA = 6
        const val SETTINGS_SCHEMA = 5
        const val LOCK_SCHEMA = 4
        const val SNAPSHOT_SCHEMA = 3
        val TABLES =
            listOf("folders", "sheets", "participants", "grades", "photos", "folder_locks", "drafts")
    }
}

// The library default can delete a corrupt database. Propagate the error without resetting user data.
private class VaultFactory(private val secret: ByteArray) : SupportSQLiteOpenHelper.Factory {
    override fun create(configuration: SupportSQLiteOpenHelper.Configuration): SupportSQLiteOpenHelper {
        val callback = configuration.callback
        val preserve = DatabaseErrorHandler { _, error -> throw error }
        return object : SQLiteOpenHelper(
            configuration.context, configuration.name, secret, null, callback.version, 0, preserve, null, false,
        ) {
            override fun onConfigure(db: SQLiteDatabase) = callback.onConfigure(db)
            override fun onCreate(db: SQLiteDatabase) = callback.onCreate(db)
            override fun onOpen(db: SQLiteDatabase) = callback.onOpen(db)
            override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) = callback.onUpgrade(db, old, new)
            override fun onDowngrade(db: SQLiteDatabase, old: Int, new: Int) = callback.onDowngrade(db, old, new)
        }
    }
}
