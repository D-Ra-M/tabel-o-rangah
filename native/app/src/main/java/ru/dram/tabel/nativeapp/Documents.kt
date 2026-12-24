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
import ru.dram.tabel.nativeapp.security.portableLock
import ru.dram.tabel.nativeapp.storage.Counts
import ru.dram.tabel.nativeapp.storage.ExtraLock
import ru.dram.tabel.nativeapp.storage.Grades
import ru.dram.tabel.nativeapp.storage.Participant
import ru.dram.tabel.nativeapp.storage.Photo
import ru.dram.tabel.nativeapp.storage.SavedRow
import ru.dram.tabel.nativeapp.storage.Sheet
import ru.dram.tabel.nativeapp.storage.TabelDatabase
import ru.dram.tabel.nativeapp.storage.size
import ru.dram.tabel.nativeapp.storage.validatePath
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.UUID

internal const val LIMIT = 6 * 1024 * 1024
internal data class Group(
    val title: String,
    val people: List<SavedRow>,
    val images: Map<Int, ByteArray> = emptyMap(),
    val weights: List<Int>? = null
)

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

internal fun Context.groups(uri: Uri): List<Group> {
    require(uri.scheme == "content")
    val title = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
        if (it.moveToFirst()) it.getString(0)?.substringBeforeLast('.') else null
    }
    return checkNotNull(contentResolver.openInputStream(uri)).buffered().use { source ->
        source.mark(2)
        val excel = source.read() == 80 && source.read() == 75
        source.reset()
        val capacity = importCapacity()
        if (excel) {
            workbook(source, capacity)
        } else {
            val data = source.bounded(capacity)
            listOf(parseDocument(data, capacity).group(title.orEmpty().ifBlank { "Таблица" }.take(NAME_LIMIT)))
        }
    }
}

internal fun importCapacity(runtime: Runtime = Runtime.getRuntime()): Int {
    val free = runtime.maxMemory() - runtime.totalMemory() + runtime.freeMemory()
    return (free / 10).coerceIn(1024L * 1024, 48L * 1024 * 1024).toInt()
}

internal fun parseDocument(bytes: ByteArray, capacity: Int = LIMIT): JSONObject {
    require(bytes.size <= capacity)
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
    return Group(optString("name", default).validTitle(), people, images, parsedPoints())
}

internal fun String.validTitle() = also { require(isNotBlank() && length <= NAME_LIMIT) }

internal class Budget(private var remaining: Int = LIMIT) {
    fun spend(bytes: Int) {
        remaining -= bytes
        require(remaining >= 0)
    }
}

internal fun TabelDatabase.document(sheet: Sheet, files: PrivateFiles?, budget: Budget = Budget()): JSONObject {
    checkShareable(sheet)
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
        try {
            budget.spend(row.toString().toByteArray().size)
        } catch (_: IllegalArgumentException) {
            throw TransferFailure("«${sheet.name}» больше 6 МиБ. Попробуйте без фото или сохраните архив.")
        }
        rows.put(row)
    }
    return JSONObject().put("name", sheet.name).put("rows", rows)
        .put("createdAt", sheet.createdAt).put("updatedAt", sheet.updatedAt)
}

internal class Importer(private val context: Context, private val db: TabelDatabase) {
    private val files = PrivateFiles(context)

    suspend fun atomic(block: Importer.() -> Unit) = photoPublication.withLock {
        db.withTransaction { block() }
        // An uncertain commit must never delete a published file. Startup also collects orphans.
    }

    fun insert(group: Group, sheet: Sheet, portrait: (Int) -> ByteArray? = { null }): Long {
        val id = db.library().add(sheet)
        append(group, id, 0, portrait)
        return id
    }

    fun append(group: Group, id: Long, offset: Int, portrait: (Int) -> ByteArray?) {
        group.people.forEachIndexed { index, person ->
            val row = db.rows().add(Participant(id, person.name, offset.toLong() + index))
            db.rows().add(Grades(row, person.counts))
            val image = (portrait(index) ?: group.images[index])?.let { scalePhoto { it.inputStream() } }
                ?: person.key?.let { files.read(UUID.fromString(it)) }
            if (image != null) {
                val key = files.put(image)
                db.rows().add(Photo(row, key.toString()))
            }
        }
    }

    /** [protect] is a table whose password is also set on the new tables. */
    suspend fun load(groups: List<Group>, parent: Long?, protect: Long? = null) {
        val weights = mutableMapOf<Long, List<Int>>()
        atomic {
            val lock = protect?.let { db.locks().extra(-it) }?.let { portableLock(JSONObject(it)) }
            loadGroups(groups, parent, weights, lock)
            val values = mutableMapOf<String, Int>()
            weights.forEach { (id, points) ->
                points.forEachIndexed { index, value -> values[pointKey(id, index)] = value }
            }
            db.stageSettings(values)
        }
        if (weights.isNotEmpty()) {
            try {
                db.finishSettings(context)
            } catch (_: java.io.IOException) {
                throw TransferFailure("Таблицы добавлены. Перезапустите приложение для применения баллов.")
            }
        }
    }

    private fun loadGroups(groups: List<Group>, parent: Long?, weights: MutableMap<Long, List<Int>>, lock: String?) {
        db.library().validatePath(parent)
        val names = db.library().sheets(parent).map { it.name }.toMutableSet()
        groups.forEach {
            var name = it.title.validTitle()
            var n = 1
            while (!names.add(name)) {
                val suffix = " (" + n++ + ")"
                name = it.title.take(NAME_LIMIT - suffix.length) + suffix
            }
            val id = insert(it, Sheet(name, parent))
            it.weights?.let { values -> weights[id] = values }
            lock?.let { record -> db.locks().insertExtra(ExtraLock(-id, record)) }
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

private fun TabelDatabase.checkShareable(sheet: Sheet) {
    require(sheet.demoKey == null)
    if (catalogRows().pending(sheet.id).isNotEmpty()) {
        throw TransferFailure("В «${sheet.name}» есть черновик. Откройте таблицу или сохраните архив.")
    }
    if (catalogRows().size(sheet.id) > 10000) {
        throw TransferFailure("В «${sheet.name}» больше 10 000 строк. Сохраните полный архив.")
    }
}
