package ru.dram.tabel.nativeapp.storage

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.RawQuery
import androidx.room.Update
import androidx.sqlite.db.SupportSQLiteQuery
import ru.dram.tabel.nativeapp.ranking.Mark
import ru.dram.tabel.nativeapp.ranking.rankingBlanks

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

data class PreviewRow(val sheetId: Long, @androidx.room.Embedded val entry: Entry)

data class SheetSize(val sheetId: Long, val total: Int)

data class FolderActivity(val folderId: Long, val latest: Long)

@Dao
interface EntryDao {
    @RawQuery
    fun previews(query: SupportSQLiteQuery): List<PreviewRow>

    @Query(
        "SELECT d.participantId FROM drafts d JOIN participants p ON p.id=d.participantId WHERE p.sheetId=:sheet"
    )
    fun pending(sheet: Long): List<Long>

    @Query("SELECT * FROM folders ORDER BY position, id")
    fun tree(): List<Folder>

    @Query("SELECT * FROM sheets WHERE deletedAt IS NOT NULL AND demoKey IS NULL")
    fun bin(): List<Sheet>

    @Query("SELECT folderId FROM sheets WHERE deletedAt IS NULL AND folderId IS NOT NULL AND demoKey IS NULL")
    fun parents(): List<Long>

    @Query("SELECT sheetId, COUNT(*) AS total FROM participants WHERE sheetId IN (:ids) GROUP BY sheetId")
    fun sizes(ids: List<Long>): List<SheetSize>

    @Query("DELETE FROM folders WHERE id IN (:ids) AND deletedAt IS NOT NULL")
    fun eraseFolders(ids: List<Long>)

    @Query("DELETE FROM sheets WHERE id IN (:ids) AND deletedAt IS NOT NULL")
    fun eraseSheets(ids: List<Long>)

    @Query(
        "SELECT p.name, g.* FROM participants p JOIN grades g ON g.participantId=p.id " +
            "WHERE p.sheetId=:sheet ORDER BY " +
            "CASE WHEN length(trim(p.name,:blanks))=0 AND five+four+three+two+one+late+absent=0 " +
            "THEN 1 ELSE 0 END, (:a*five+:b*four+:c*three+:d*two+:e*one+:f*late+:g*absent) DESC, " +
            "p.position, p.id LIMIT 3"
    )
    @Suppress("LongParameterList")
    fun leaders(
        sheet: Long,
        a: Int = Mark.Five.points,
        b: Int = Mark.Four.points,
        c: Int = Mark.Three.points,
        d: Int = Mark.Two.points,
        e: Int = Mark.One.points,
        f: Int = Mark.Late.points,
        g: Int = Mark.Absent.points,
        blanks: String = rankingBlanks
    ): List<Entry>

    @Query(
        "SELECT p.name, g.* FROM participants p JOIN grades g ON g.participantId=p.id " +
            "WHERE p.sheetId=:sheet ORDER BY p.position, p.id LIMIT :limit"
    )
    fun entries(sheet: Long, limit: Int): List<Entry>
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
    @Query(
        "SELECT p.name, g.* FROM participants p JOIN grades g ON g.participantId=p.id " +
            "WHERE p.sheetId=:sheet ORDER BY p.position, p.id LIMIT :limit OFFSET :offset"
    )
    fun page(sheet: Long, limit: Int, offset: Int): List<Entry>

    @Query(
        "SELECT EXISTS(SELECT 1 FROM drafts d JOIN participants p ON p.id=d.participantId " +
            "JOIN grades g ON g.participantId=p.id WHERE p.sheetId=:sheet AND d.baseRevision != g.revision)"
    )
    fun conflicts(sheet: Long): Boolean

    @Query("SELECT * FROM drafts WHERE participantId IN (:ids)")
    fun draftsForPage(ids: List<Long>): List<Draft>

    @Query("SELECT * FROM photos WHERE participantId IN (:ids)")
    fun photosForPage(ids: List<Long>): List<Photo>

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

@androidx.room.Entity(tableName = "extra_locks")
data class ExtraLock(@androidx.room.PrimaryKey val target: Long, val keyRef: String)

@Dao
interface LockDao {
    @Query("SELECT keyRef FROM extra_locks WHERE target=:id")
    fun extra(id: Long): String?

    @Insert
    fun insertExtra(lock: ExtraLock)

    @Update
    fun updateExtra(lock: ExtraLock)

    @Query("DELETE FROM extra_locks WHERE target=:id")
    fun deleteExtra(id: Long)

    @Query("DELETE FROM extra_locks WHERE target < 0 AND -target NOT IN (SELECT id FROM sheets)")
    fun cleanExtra()

    @Query("SELECT folderId FROM folder_locks UNION ALL SELECT target FROM extra_locks WHERE target<0")
    fun ids(): List<Long>

    @Query("SELECT * FROM folder_locks WHERE folderId=:id")
    fun read(id: Long): FolderLock?

    @Insert
    fun add(lock: FolderLock)

    @Update
    fun update(lock: FolderLock)

    @Query("DELETE FROM folder_locks WHERE folderId=:id")
    fun remove(id: Long)
}

@Dao
interface EditorDao {
    @Query(
        "SELECT folderId, MAX(updatedAt) AS latest FROM sheets WHERE deletedAt IS NULL " +
            "AND folderId IS NOT NULL AND demoKey IS NULL GROUP BY folderId"
    )
    fun activity(): List<FolderActivity>

    @Query("SELECT fileKey FROM photos")
    fun referencedFiles(): List<String>

    @Query("UPDATE participants SET name=:name WHERE id=:id AND sheetId=:sheet")
    fun rename(sheet: Long, id: Long, name: String): Int

    @Query("DELETE FROM participants WHERE sheetId=:sheet AND id IN (:ids)")
    fun remove(sheet: Long, ids: List<Long>): Int

    @Query("SELECT photos.* FROM photos JOIN participants p ON p.id=participantId WHERE p.sheetId=:sheet")
    fun photos(sheet: Long): List<Photo>

    @Query("DELETE FROM photos WHERE participantId=:id")
    fun clearPhoto(id: Long)

    @Query("SELECT COALESCE(MAX(position), -1)+1 FROM participants WHERE sheetId=:sheet")
    fun next(sheet: Long): Long
}

fun EntryDao.size(sheet: Long): Int = sizes(listOf(sheet)).firstOrNull()?.total ?: 0
