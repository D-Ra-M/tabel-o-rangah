@file:Suppress("MagicNumber", "TooManyFunctions")

package ru.dram.tabel.nativeapp

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import android.util.JsonReader
import android.util.JsonToken
import androidx.room.withTransaction
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import ru.dram.tabel.nativeapp.security.PrivateFiles
import ru.dram.tabel.nativeapp.storage.Counts
import ru.dram.tabel.nativeapp.storage.Grades
import ru.dram.tabel.nativeapp.storage.Participant
import ru.dram.tabel.nativeapp.storage.Photo
import ru.dram.tabel.nativeapp.storage.SavedRow
import ru.dram.tabel.nativeapp.storage.Sheet
import ru.dram.tabel.nativeapp.storage.TabelDatabase
import ru.dram.tabel.nativeapp.storage.validatePath
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.UUID

internal const val LIMIT = 6 * 1024 * 1024
internal data class Group(val title: String, val people: List<SavedRow>, val images: Map<Int, ByteArray> = emptyMap())

internal fun InputStream.bounded(limit: Int = LIMIT): ByteArray {
    val result = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    var n = read(buffer)
    while (n >= 0) {
        require(result.size() + n <= limit)
        result.write(buffer, 0, n)
        n = read(buffer)
    }
    return result.toByteArray()
}

internal fun Context.bytes(uri: Uri): ByteArray {
    require(uri.scheme == "content")
    return checkNotNull(contentResolver.openInputStream(uri)).use { it.bounded() }
}

internal fun Context.groups(uri: Uri): List<Group> {
    val data = bytes(uri)
    if (data.take(2) == listOf<Byte>(80, 75)) return workbook(data)
    val title = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
        if (it.moveToFirst()) it.getString(0)?.substringBeforeLast('.') else null
    }
    return listOf(parseDocument(data).group(title.orEmpty().ifBlank { "Таблица" }.take(NAME_LIMIT)))
}

internal fun parseDocument(bytes: ByteArray): JSONObject {
    require(bytes.size <= LIMIT)
    val text = bytes.decodeToString(throwOnInvalidSequence = true).removePrefix("\uFEFF").trim()
    require(text.startsWith("{") && text.endsWith("}"))
    JsonReader(text.reader()).use { validateJson(it, 0, Budget()) }
    val reader = org.json.JSONTokener(text)
    val result = reader.nextValue() as JSONObject
    require(reader.nextClean().code == 0)
    return result
}

internal fun grade(value: String): Int = value.trim().ifEmpty { "0" }.removeSuffix(".0").toInt()

internal fun JSONObject.group(default: String): Group {
    val rows = getJSONArray("rows")
    require(rows.length() <= 10000)
    val images = mutableMapOf<Int, ByteArray>()
    val people = List(rows.length()) { index ->
        val row = rows.getJSONObject(index)
        val g = row.getJSONObject("grades")
        fun count(key: String) = grade(g.optString(key, "0"))
        val scores =
            Counts(count("5"), count("4"), count("3"), count("2"), count("1"), count("0"), grade(row.optString("n")))
        val photo = row.optString("photo")
        if (photo.isNotEmpty()) {
            require(photo.startsWith("data:image/") && photo.contains(";base64,"))
            images[index] = Base64.decode(photo.substringAfter(";base64,"), Base64.DEFAULT)
        }
        val name = row.get("name") as String
        require(name.length <= PERSON_LIMIT)
        SavedRow(name, scores, null)
    }
    return Group(optString("name", default).validTitle(), people, images)
}

internal fun String.validTitle() = also { require(isNotBlank() && length <= NAME_LIMIT) }

internal class Budget {
    private var remaining = LIMIT
    fun spend(bytes: Int) {
        remaining -= bytes
        require(remaining >= 0)
    }
}

internal fun TabelDatabase.document(sheet: Sheet, files: PrivateFiles?, budget: Budget = Budget()): JSONObject {
    require(sheet.demoKey == null && catalogRows().pending(sheet.id).isEmpty())
    require(catalogRows().size(sheet.id) <= 10000)
    val photos = editor().photos(sheet.id).associate { it.participantId to it.fileKey }
    val rows = JSONArray()
    catalogRows().entries(sheet.id, -1).forEach { entry ->
        val grades = JSONObject()
        val numbers = entry.grades.counts.values()
        repeat(6) { grades.put((5 - it).toString(), numbers[it]) }
        val row = JSONObject().put("name", entry.name).put("grades", grades).put("n", numbers.last())
        val key = photos[entry.grades.participantId]
        if (files != null && key != null) {
            val photo = files.read(UUID.fromString(key))
            row.put("photo", "data:image/jpeg;base64," + Base64.encodeToString(photo, Base64.NO_WRAP))
        }
        budget.spend(row.toString().toByteArray().size)
        rows.put(row)
    }
    return JSONObject().put("name", sheet.name).put("rows", rows)
        .put("createdAt", sheet.createdAt).put("updatedAt", sheet.updatedAt)
}

internal class Importer(context: Context, private val db: TabelDatabase) {
    private val files = PrivateFiles(context)

    suspend fun atomic(block: Importer.() -> Unit) = photoPublication.withLock {
        db.withTransaction { block() }
        // An uncertain commit must never delete a published file. Startup also collects orphans.
    }

    fun insert(group: Group, sheet: Sheet, portrait: (Int) -> ByteArray? = { null }) {
        val id = db.library().add(sheet)
        group.people.forEachIndexed { index, person ->
            val row = db.rows().add(Participant(id, person.name, index.toLong()))
            db.rows().add(Grades(row, person.counts))
            val image = (portrait(index) ?: group.images[index])?.let { scalePhoto { it.inputStream() } }
                ?: person.key?.let { files.read(UUID.fromString(it)) }
            if (image != null) {
                val key = files.put(image)
                db.rows().add(Photo(row, key.toString()))
            }
        }
    }

    suspend fun load(groups: List<Group>, parent: Long?) = atomic {
        db.library().validatePath(parent)
        val names = db.library().sheets(parent).map { it.name }.toMutableSet()
        groups.forEach {
            var name = it.title.validTitle()
            var n = 1
            while (!names.add(name)) {
                val suffix = " (" + n++ + ")"
                name = it.title.take(NAME_LIMIT - suffix.length) + suffix
            }
            insert(it, Sheet(name, parent))
        }
    }
}

private fun validateJson(reader: JsonReader, depth: Int, budget: Budget) {
    require(depth < 16)
    budget.spend(32)
    when (reader.peek()) {
        JsonToken.BEGIN_OBJECT -> {
            reader.beginObject()
            val names = mutableSetOf<String>()
            while (reader.hasNext()) {
                require(names.add(reader.nextName()))
                validateJson(reader, depth + 1, budget)
            }
            reader.endObject()
        }
        JsonToken.BEGIN_ARRAY -> {
            reader.beginArray()
            while (reader.hasNext()) validateJson(reader, depth + 1, budget)
            reader.endArray()
        }
        else -> reader.skipValue()
    }
    if (depth == 0) require(reader.peek() == JsonToken.END_DOCUMENT)
}
