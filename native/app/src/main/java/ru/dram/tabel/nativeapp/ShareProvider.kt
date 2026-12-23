package ru.dram.tabel.nativeapp

import android.content.ClipData
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import androidx.room.withTransaction
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import ru.dram.tabel.nativeapp.security.PrivateFiles
import ru.dram.tabel.nativeapp.storage.Sheet
import ru.dram.tabel.nativeapp.storage.TabelDatabase
import java.io.FileNotFoundException
import java.util.UUID

private const val JSON_TYPE = "application/json"

internal suspend fun TabelDatabase.tableBytes(sheet: Sheet, files: PrivateFiles?, points: List<Int>): ByteArray {
    val bytes = withTransaction {
        val current = checkNotNull(library().sheet(sheet.id))
        require(current.deletedAt == null && current.folderId == sheet.folderId)
        document(current, files).put("points", JSONArray(points)).toString().toByteArray()
    }
    if (bytes.size > LIMIT) throw TransferFailure("«${sheet.name}» больше 6 МиБ. Попробуйте без фото.")
    return bytes
}

internal fun uniqueJsonName(title: String, names: MutableSet<String>): String {
    val name = title.replace(Regex("[^\\p{L}\\p{N} ._-]"), "_")
    var unique = name
    var copy = 2
    while (!names.add("$unique.json".lowercase())) unique = "$name (${copy++})"
    return "$unique.json"
}

internal suspend fun Context.sendTables(db: TabelDatabase, sheets: List<Sheet>, photos: Boolean): Intent {
    return sendTables(db, sheets, if (photos) sheets.map { it.id }.toSet() else emptySet())
}

internal suspend fun Context.sendTables(db: TabelDatabase, sheets: List<Sheet>, photos: Set<Long>): Intent {
    require(sheets.isNotEmpty())
    val files = PrivateFiles(this)
    val cache = PrivateFiles(this, temporary = true)
    cache.cleanup()
    val prefs = catalog.data.first()
    val uris = ArrayList<Uri>()
    val names = mutableSetOf<String>()
    sheets.forEach { sheet ->
        val bytes = db.tableBytes(sheet, files.takeIf { sheet.id in photos }, prefs.points(sheet.id))
        val unique = uniqueJsonName(sheet.name, names)
        uris.add(
            Uri.Builder().scheme("content").authority(packageName + ".share")
                .appendPath(cache.put(bytes).toString()).appendPath(unique)
                .appendQueryParameter("bytes", bytes.size.toString()).build()
        )
    }
    val multiple = uris.size > 1
    return Intent(if (multiple) Intent.ACTION_SEND_MULTIPLE else Intent.ACTION_SEND).apply {
        type = JSON_TYPE
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        clipData = ClipData("Таблицы", arrayOf(JSON_TYPE), ClipData.Item(uris.first())).apply {
            uris.drop(1).forEach { addItem(ClipData.Item(it)) }
        }
        if (multiple) {
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        } else {
            putExtra(Intent.EXTRA_STREAM, uris.first())
        }
    }
}

class ShareProvider : ContentProvider() {
    override fun onCreate() = true
    override fun getType(uri: Uri) = JSON_TYPE
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0

    private fun read(uri: Uri): ByteArray = runCatching {
        val key = UUID.fromString(uri.pathSegments.first())
        PrivateFiles(checkNotNull(context), temporary = true).read(key)
    }.getOrElse { throw FileNotFoundException() }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): MatrixCursor {
        val supported = listOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        val columns = projection?.filter { it in supported } ?: supported
        val size by lazy { uri.getQueryParameter("bytes")?.toIntOrNull() ?: read(uri).size }
        return MatrixCursor(columns.toTypedArray()).apply {
            addRow(columns.map { if (it == OpenableColumns.SIZE) size else uri.lastPathSegment })
        }
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw FileNotFoundException()
        return openPipeHelper(uri, JSON_TYPE, null, read(uri)) { fd, _, _, _, data ->
            runCatching { ParcelFileDescriptor.AutoCloseOutputStream(fd).use { it.write(data) } }
        }
    }
}
