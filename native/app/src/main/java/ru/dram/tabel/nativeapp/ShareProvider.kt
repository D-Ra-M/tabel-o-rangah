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
import ru.dram.tabel.nativeapp.security.PrivateFiles
import ru.dram.tabel.nativeapp.storage.Sheet
import ru.dram.tabel.nativeapp.storage.TabelDatabase
import java.io.FileNotFoundException
import java.util.UUID

private const val JSON_TYPE = "application/json"

internal suspend fun Context.sendTables(db: TabelDatabase, sheets: List<Sheet>, photos: Boolean): Intent {
    require(sheets.isNotEmpty())
    val files = if (photos) PrivateFiles(this) else null
    val cache = PrivateFiles(this, temporary = true)
    cache.cleanup()
    val uris = ArrayList<Uri>()
    sheets.forEachIndexed { index, sheet ->
        val bytes = db.withTransaction {
            val current = checkNotNull(db.library().sheet(sheet.id))
            require(current.deletedAt == null && current.folderId == sheet.folderId)
            db.document(current, files).toString().toByteArray()
        }
        require(bytes.size <= LIMIT)
        val name = sheet.name.replace(Regex("[^\\p{L}\\p{N} ._-]"), "_")
        val prefix = if (sheets.size > 1) (index + 1).toString() + " " else ""
        uris.add(
            Uri.Builder().scheme("content").authority(packageName + ".share")
                .appendPath(cache.put(bytes).toString()).appendPath(prefix + name + ".json").build()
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
        val fields = mapOf(OpenableColumns.DISPLAY_NAME to uri.lastPathSegment, OpenableColumns.SIZE to read(uri).size)
        val columns = projection?.filter { it in fields } ?: fields.keys.toList()
        return MatrixCursor(columns.toTypedArray()).apply { addRow(columns.map { fields[it] }) }
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw FileNotFoundException()
        return openPipeHelper(uri, JSON_TYPE, null, read(uri)) { fd, _, _, _, data ->
            runCatching { ParcelFileDescriptor.AutoCloseOutputStream(fd).use { it.write(data) } }
        }
    }
}
