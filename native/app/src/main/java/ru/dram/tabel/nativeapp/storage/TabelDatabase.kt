package ru.dram.tabel.nativeapp.storage

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.DeleteTable
import androidx.room.RoomDatabase
import androidx.room.migration.AutoMigrationSpec

/** The per-grade journal was written but never shown. Table versions are kept in Snapshot. */
@DeleteTable(tableName = "history")
class DropGradeJournal : AutoMigrationSpec

@Database(
    entities = [
        Folder::class, Sheet::class, Participant::class, Grades::class,
        Photo::class, FolderLock::class, ExtraLock::class, Draft::class, Snapshot::class,
        PendingSetting::class,
    ],
    version = 6,
    autoMigrations = [
        AutoMigration(from = 1, to = 2),
        AutoMigration(from = 2, to = 3),
        AutoMigration(from = 3, to = 4),
        AutoMigration(from = 4, to = 5),
        AutoMigration(from = 5, to = 6, spec = DropGradeJournal::class)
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

    companion object {
        @Volatile
        private var instance: TabelDatabase? = null

        fun get(context: Context): TabelDatabase = instance ?: synchronized(this) {
            instance ?: SecureDatabase(context.applicationContext, "tabel.db").open()
                .also { instance = it }
        }
    }
}
