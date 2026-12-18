package ru.dram.tabel.nativeapp.storage

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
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
    abstract fun library(): LibraryDao
    abstract fun rows(): RowDao
    abstract fun journal(): JournalDao

    suspend fun verifyIntegrity() = withTransaction {
        val sqlite = openHelper.writableDatabase
        sqlite.query("PRAGMA quick_check").use { check(it.moveToFirst() && it.getString(0) == "ok") }
        sqlite.query("PRAGMA foreign_key_check").use { check(!it.moveToFirst()) }
    }

    companion object {
        @Volatile
        private var instance: TabelDatabase? = null

        fun get(context: Context): TabelDatabase = instance ?: synchronized(this) {
            instance ?: open(context, "tabel.db").also { instance = it }
        }

        fun open(context: Context, name: String): TabelDatabase =
            Room.databaseBuilder(context.applicationContext, TabelDatabase::class.java, name).build()
    }
}
