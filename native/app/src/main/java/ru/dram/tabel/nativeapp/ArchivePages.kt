package ru.dram.tabel.nativeapp

import org.json.JSONArray
import org.json.JSONObject
import ru.dram.tabel.nativeapp.security.PrivateFiles
import ru.dram.tabel.nativeapp.storage.Counts
import ru.dram.tabel.nativeapp.storage.Draft
import ru.dram.tabel.nativeapp.storage.Grades
import ru.dram.tabel.nativeapp.storage.Sheet
import ru.dram.tabel.nativeapp.storage.TabelDatabase
import ru.dram.tabel.nativeapp.storage.size
import java.io.DataInputStream
import java.io.DataOutputStream
import java.util.UUID

internal const val PAGE_ROWS = 256

internal fun archiveCounts(saved: Grades, draft: Draft?, alternate: Boolean): Counts = when {
    draft == null -> saved.counts
    alternate || draft.baseRevision == saved.revision -> draft.counts
    else -> saved.counts
}

internal fun draftTitle(title: String): String {
    val suffix = " (Черновик)"
    val prefix = title.take(NAME_LIMIT - suffix.length).trimEnd().dropLastWhile { it.isHighSurrogate() }
    return prefix + suffix
}

internal class ArchiveWriter(
    private val db: TabelDatabase,
    private val files: PrivateFiles,
    private val records: Records,
    private val output: DataOutputStream
) {
    fun write(id: Long, header: JSONObject) {
        val dao = db.catalogRows()
        val count = dao.size(id)
        val conflict = db.journal().conflicts(id)
        header.put("length", count).put("conflict", conflict)
        records.write(output, header.toString().toByteArray())
        for (alternate in if (conflict) listOf(false, true) else listOf(false)) {
            for (offset in 0 until count step PAGE_ROWS) {
                val rows = JSONArray()
                val portraits = mutableListOf<String>()
                val page = db.journal().page(id, PAGE_ROWS, offset)
                check(page.size == minOf(PAGE_ROWS, count - offset))
                val ids = page.map { it.grades.participantId }
                val drafts = db.journal().draftsForPage(ids).associateBy { it.participantId }
                val photos = db.journal().photosForPage(ids).associate { it.participantId to it.fileKey }
                for (entry in page) {
                    val person = entry.grades.participantId
                    val draft = drafts[person]
                    val counts = archiveCounts(entry.grades, draft, alternate)
                    val photo = photos[person]
                    photo?.let(portraits::add)
                    rows.put(archiveRow(entry.name, counts, photo != null))
                }
                val data = JSONObject().put("rows", rows)
                records.write(output, data.toString().toByteArray())
                portraits.forEach { records.write(output, files.read(UUID.fromString(it))) }
            }
        }
    }
}

@Suppress("MagicNumber")
private fun archiveRow(name: String, counts: Counts, photo: Boolean): JSONObject {
    val grades = JSONObject()
    val values = counts.values()
    repeat(6) { grades.put((5 - it).toString(), values[it]) }
    return JSONObject().put("name", name).put("grades", grades).put("n", values.last()).put("portrait", photo)
}

internal class ArchiveReader(
    private val db: TabelDatabase,
    private val importer: Importer,
    private val records: Records,
    private val input: DataInputStream
) {
    fun read(header: JSONObject, sheet: Sheet): List<Long> {
        val length = header.get("length").toString().toInt()
        require(length >= 0)
        val versions = mutableListOf(sheet)
        if (header.getBoolean("conflict")) versions.add(sheet.copy(name = draftTitle(sheet.name)))
        return versions.map { version ->
            val id = db.library().add(version)
            for (offset in 0 until length step PAGE_ROWS) {
                val page = parseDocument(records.read(input))
                val rows = page.getJSONArray("rows")
                require(rows.length() == minOf(PAGE_ROWS, length - offset))
                importer.append(page.group(version.name), id, offset) { row ->
                    if (rows.getJSONObject(row).getBoolean("portrait")) records.read(input) else null
                }
            }
            id
        }
    }
}
