package ru.dram.tabel.nativeapp.storage

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.withTransaction

@Database(
    entities = [
        Folder::class, Sheet::class, Participant::class, Grades::class,
        Photo::class, FolderLock::class, Draft::class, Change::class,
    ],
    version = 2,
    autoMigrations = [AutoMigration(from = 1, to = 2)],
    exportSchema = true,
)
abstract class TabelDatabase : RoomDatabase() {
    abstract fun editor(): EditorDao
    abstract fun library(): LibraryDao
    abstract fun catalogRows(): EntryDao
    abstract fun rows(): RowDao
    abstract fun journal(): JournalDao
    abstract fun locks(): LockDao

    suspend fun verifyIntegrity() = withTransaction {
        val sqlite = openHelper.writableDatabase
        sqlite.query("PRAGMA quick_check").use { check(it.moveToFirst() && it.getString(0) == "ok") }
        sqlite.query("PRAGMA foreign_key_check").use { check(!it.moveToFirst()) }
    }

    companion object {
        @Volatile
        private var instance: TabelDatabase? = null

        fun get(context: Context): TabelDatabase = instance ?: synchronized(this) {
            instance ?: SecureDatabase(context.applicationContext, "tabel.db").open()
                .also { instance = it }
        }
    }
}
