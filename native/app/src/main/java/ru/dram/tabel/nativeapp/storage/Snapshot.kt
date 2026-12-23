@file:Suppress("MagicNumber")

package ru.dram.tabel.nativeapp.storage

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import ru.dram.tabel.nativeapp.ranking.POINT_LIMIT
import ru.dram.tabel.nativeapp.ranking.defaults
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

@Entity(
    foreignKeys = [ForeignKey(Sheet::class, ["id"], ["sheet"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("sheet"), Index("time")]
)
class Snapshot(
    val sheet: Long,
    val time: Long,
    val payload: ByteArray,
    val files: String,
    @PrimaryKey(autoGenerate = true) val id: Long = 0
)

data class HistoryPage(val rows: List<SavedRow>, val weights: List<Int>?)

data class Stamp(val id: Long, val time: Long)
data class SavedRow(val name: String, val counts: Counts, val key: String?)

@Dao
interface VersionDao {
    @Insert
    fun add(snapshot: Snapshot)

    @Query("SELECT substr(payload,:start,262144) FROM Snapshot WHERE id=:id AND sheet=:sheet")
    fun chunk(id: Long, sheet: Long, start: Int): ByteArray?

    @Transaction
    fun read(id: Long, sheet: Long): List<SavedRow> = page(id, sheet).rows

    @Transaction
    fun page(id: Long, sheet: Long): HistoryPage {
        val buffer = ByteArrayOutputStream()
        do {
            val part = checkNotNull(chunk(id, sheet, buffer.size() + 1))
            buffer.write(part)
        } while (part.size == 262144)
        return decode(buffer.toByteArray())
    }

    @Query("SELECT id,time FROM Snapshot WHERE sheet=:sheet ORDER BY id DESC")
    fun list(sheet: Long): List<Stamp>

    @Query("SELECT DISTINCT files FROM Snapshot WHERE files!=''")
    fun files(): List<String>

    @Query("DELETE FROM Snapshot WHERE time < :cutoff")
    fun expire(cutoff: Long)

    @Query("SELECT coalesce(sum(length(payload)+length(files)),0) FROM Snapshot")
    fun size(): Long

    @Query("DELETE FROM Snapshot WHERE id=(SELECT min(id) FROM Snapshot)")
    fun trim()

    @Query("SELECT * FROM sheets WHERE demoKey IS NULL ORDER BY id")
    fun sheets(): List<Sheet>
}

internal fun TabelDatabase.prune() {
    versions().expire(System.currentTimeMillis() - TimeUnit.DAYS.toMillis(7))
    while (versions().size() > 32L * 1024 * 1024) versions().trim()
}

internal fun TabelDatabase.capture(id: Long, weights: List<Int> = defaults) {
    if (library().sheet(id)?.demoKey != null) return
    val entries = catalogRows().entries(id, -1)
    val photos = editor().photos(id).associate { it.participantId to it.fileKey }
    val buffer = ByteArrayOutputStream()
    DataOutputStream(GZIPOutputStream(buffer)).use { output ->
        require(weights.size == defaults.size)
        output.writeInt(-1)
        weights.forEach(output::writeInt)
        output.writeInt(entries.size)
        entries.forEach {
            output.writeUTF(it.name)
            it.grades.counts.values().forEach(output::writeInt)
            output.writeUTF(photos[it.grades.participantId].orEmpty())
        }
    }
    val keys = photos.values.joinToString(",")
    check(buffer.size() + keys.length <= 32 * 1024 * 1024)
    versions().add(Snapshot(id, System.currentTimeMillis(), buffer.toByteArray(), keys))
    prune()
}

private fun decode(payload: ByteArray) = DataInputStream(GZIPInputStream(payload.inputStream())).use {
    val marker = it.readInt()
    val weights = if (marker == -1) {
        List(defaults.size) { _ -> it.readInt().also { n -> require(n in -POINT_LIMIT..POINT_LIMIT) } }
    } else {
        null
    }
    val count = if (weights == null) marker else it.readInt()
    val rows = List(count) { _ ->
        val name = it.readUTF()
        val numbers =
            Counts(it.readInt(), it.readInt(), it.readInt(), it.readInt(), it.readInt(), it.readInt(), it.readInt())
        SavedRow(name, numbers, it.readUTF().ifEmpty { null })
    }
    HistoryPage(rows, weights)
}
