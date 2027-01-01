package ru.dram.tabel.nativeapp.storage

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import ru.dram.tabel.nativeapp.ranking.MAX_COUNT
import ru.dram.tabel.nativeapp.ranking.Mark

@Entity(
    tableName = "folders",
    foreignKeys = [ForeignKey(Folder::class, ["id"], ["parentId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("parentId"), Index("deletedAt")],
)
data class Folder(
    val name: String,
    val parentId: Long? = null,
    val color: Int = 0,
    val position: Long = 0,
    val deletedAt: Long? = null,
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
)

@Entity(
    tableName = "sheets",
    foreignKeys = [ForeignKey(Folder::class, ["id"], ["folderId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("folderId", "deletedAt"), Index("deletedAt"), Index(value = ["demoKey"], unique = true)],
)
data class Sheet(
    val name: String,
    val folderId: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt,
    val position: Long = 0,
    val deletedAt: Long? = null,
    val demoKey: String? = null,
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
)

@Entity(
    tableName = "participants",
    foreignKeys = [ForeignKey(Sheet::class, ["id"], ["sheetId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("sheetId", "position")],
)
data class Participant(
    val sheetId: Long,
    val name: String,
    val position: Long,
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
)

data class Counts(
    val five: Int = 0,
    val four: Int = 0,
    val three: Int = 0,
    val two: Int = 0,
    val one: Int = 0,
    val late: Int = 0,
    val absent: Int = 0,
) {
    init {
        require(values().all { it in 0..MAX_COUNT })
    }

    fun values() = listOf(five, four, three, two, one, late, absent)

    fun increment(mark: Mark): Counts = when (mark) {
        Mark.Five -> copy(five = five + 1)
        Mark.Four -> copy(four = four + 1)
        Mark.Three -> copy(three = three + 1)
        Mark.Two -> copy(two = two + 1)
        Mark.One -> copy(one = one + 1)
        Mark.Late -> copy(late = late + 1)
        Mark.Absent -> copy(absent = absent + 1)
    }
}

@Entity(
    tableName = "grades",
    foreignKeys = [ForeignKey(Participant::class, ["id"], ["participantId"], onDelete = ForeignKey.CASCADE)],
)
data class Grades(
    @PrimaryKey val participantId: Long,
    @Embedded val counts: Counts,
    val revision: Long = 0,
)

@Entity(
    tableName = "photos",
    foreignKeys = [ForeignKey(Participant::class, ["id"], ["participantId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["fileKey"], unique = true)],
)
data class Photo(@PrimaryKey val participantId: Long, val fileKey: String)

@Entity(
    tableName = "folder_locks",
    foreignKeys = [ForeignKey(Folder::class, ["id"], ["folderId"], onDelete = ForeignKey.CASCADE)],
)
data class FolderLock(@PrimaryKey val folderId: Long, val keyRef: String)

@Entity(
    tableName = "drafts",
    foreignKeys = [ForeignKey(Participant::class, ["id"], ["participantId"], onDelete = ForeignKey.CASCADE)],
)
data class Draft(
    @PrimaryKey val participantId: Long,
    val baseRevision: Long,
    @Embedded val counts: Counts,
)

@Entity(
    tableName = "history",
    primaryKeys = ["participantId", "revision"],
    foreignKeys = [ForeignKey(Participant::class, ["id"], ["participantId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("savedAt")],
)
data class Change(
    val participantId: Long,
    val revision: Long,
    val savedAt: Long,
    @Embedded val counts: Counts,
)

data class Entry(val name: String, @Embedded val grades: Grades)
