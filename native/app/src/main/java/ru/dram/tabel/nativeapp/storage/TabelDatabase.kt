package ru.dram.tabel.nativeapp.storage

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.withTransaction

@Database(
    entities = [
        Folder::class, Sheet::class, Participant::class, Grades::class,
        Photo::class, FolderLock::class, ExtraLock::class, Draft::class, Change::class, Snapshot::class,
        PendingSetting::class,
    ],
    version = 5,
    autoMigrations = [
        AutoMigration(from = 1, to = 2),
        AutoMigration(from = 2, to = 3),
        AutoMigration(from = 3, to = 4),
        AutoMigration(from = 4, to = 5)
    ],
    exportSchema = true,
)
abstract class TabelDatabase : RoomDatabase() {
    abstract fun pendingSettings(): PendingSettingsDao
    abstract fun editor(): EditorDao
    abstract fun library(): LibraryDao
    abstract fun catalogRows(): EntryDao
    abstract fun rows(): RowDao
    abstract fun versions(): VersionDao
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
