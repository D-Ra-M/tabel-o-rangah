package ru.dram.tabel.nativeapp.storage

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update

@Dao
interface LibraryDao {
    @Insert
    fun add(folder: Folder): Long

    @Insert
    fun add(sheet: Sheet): Long

    @Query("SELECT * FROM folders WHERE id=:id")
    fun folder(id: Long): Folder?

    @Query("SELECT * FROM sheets WHERE id=:id")
    fun sheet(id: Long): Sheet?

    @Update
    fun update(folder: Folder)

    @Update
    fun update(sheet: Sheet)

    @Query("SELECT * FROM sheets WHERE folderId IS :parent AND deletedAt IS NULL ORDER BY position, id")
    fun sheets(parent: Long?): List<Sheet>

    @Query("SELECT * FROM folders WHERE parentId IS :parent AND deletedAt IS NULL ORDER BY position, id")
    fun folders(parent: Long?): List<Folder>

    @Query("DELETE FROM sheets WHERE deletedAt <= :cutoff")
    fun purgeSheets(cutoff: Long): Int

    @Query("DELETE FROM folders WHERE deletedAt <= :cutoff")
    fun purgeFolders(cutoff: Long): Int
}

@Dao
interface RowDao {
    @Query("SELECT * FROM sheets WHERE demoKey='rating'")
    fun example(): Sheet?

    @Insert
    fun add(row: Participant): Long

    @Insert
    fun add(grades: Grades)

    @Insert
    fun add(photo: Photo)

    @Query("SELECT * FROM participants WHERE sheetId=:sheetId ORDER BY position, id")
    fun rows(sheetId: Long): List<Participant>

    @Query("SELECT sheetId FROM participants WHERE id=:id")
    fun owner(id: Long): Long

    @Query("SELECT * FROM grades WHERE participantId=:id")
    fun grades(id: Long): Grades

    @Update
    fun update(grades: Grades)

    @Query("UPDATE sheets SET updatedAt=:now WHERE id=:sheetId")
    fun touch(sheetId: Long, now: Long)

    @Query("SELECT * FROM photos WHERE participantId=:id")
    fun photo(id: Long): Photo?
}

@Dao
interface JournalDao {
    @Insert
    fun stage(draft: Draft)

    @Query("SELECT * FROM drafts WHERE participantId=:id")
    fun pending(id: Long): Draft?

    @Query("DELETE FROM drafts WHERE participantId=:id")
    fun clear(id: Long)

    @Insert
    fun record(entry: Change)

    @Query("SELECT * FROM history WHERE participantId=:id ORDER BY revision DESC LIMIT 1")
    fun latest(id: Long): Change?

    @Query("DELETE FROM history WHERE savedAt < :cutoff")
    fun expire(cutoff: Long)
}

@Dao
interface LockDao {
    @Query("SELECT * FROM folder_locks WHERE folderId=:id")
    fun read(id: Long): FolderLock?

    @Insert
    fun add(lock: FolderLock)

    @Update
    fun update(lock: FolderLock)

    @Query("DELETE FROM folder_locks WHERE folderId=:id")
    fun remove(id: Long)
}
