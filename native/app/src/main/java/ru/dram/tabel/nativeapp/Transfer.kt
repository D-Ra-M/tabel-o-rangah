@file:Suppress("MagicNumber")

package ru.dram.tabel.nativeapp

import android.content.Context
import android.util.Base64
import androidx.room.withTransaction
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject
import ru.dram.tabel.nativeapp.security.PrivateFiles
import ru.dram.tabel.nativeapp.security.portableLock
import ru.dram.tabel.nativeapp.security.randomBytes
import ru.dram.tabel.nativeapp.storage.ExtraLock
import ru.dram.tabel.nativeapp.storage.Folder
import ru.dram.tabel.nativeapp.storage.FolderLock
import ru.dram.tabel.nativeapp.storage.Sheet
import ru.dram.tabel.nativeapp.storage.TabelDatabase
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.io.OutputStream

private val keys = listOf("viewTab", "sortTab", "ungroup") +
    listOf("sort", "grid", "reverse").flatMap { listOf(it + "true", it + "false") }

private fun JSONObject.number(key: String) = get(key).toString().toLong()
private fun JSONObject.optional(key: String) = if (has(key)) number(key) else null
private fun JSONArray.objects() = List(length()) { getJSONObject(it) }

internal class Transfer(
    private val context: Context,
    private val db: TabelDatabase,
    private val grants: Set<Long> = emptySet()
) {
    private fun lockedTables(): Map<Long, JSONObject> = db.locks().ids().filter { it < 0 }.associate { id ->
        require(id in grants)
        -id to JSONObject(checkNotNull(db.locks().extra(id)))
    }

    suspend fun export(stream: OutputStream, password: String) {
        val out = DataOutputStream(stream)
        val key = if (password.isEmpty()) null else randomBytes(32)
        val records = Records(key, PAGED_VERSION)
        val prefs = context.catalog.data.first()
        val settings = JSONObject().put("theme", Appearance.read(context.settings.data.first()[themeKey]).name)
        settings.writePoints(prefs)
        keys.forEach {
            val value = when (it) {
                "sorttrue" -> prefs.layout(true).order.ordinal
                "gridtrue" -> if (prefs.layout(true).grid) 1 else 0
                else -> prefs.value(it)
            }
            settings.put(it, value)
        }
        val files = PrivateFiles(context)
        db.withTransaction {
            val demo = db.rows().example()?.folderId
            val folders = db.catalogRows().tree().filter { it.id != demo }.map {
                val lock = db.locks().read(it.id)
                require(lock == null || it.id in grants)
                JSONObject().put("id", it.id).put("name", it.name).put("parent", it.parentId)
                    .put("foldersGrid", prefs.layout(true, it.id).grid)
                    .put("tablesGrid", prefs.layout(false, it.id).grid)
                    .put("lock", lock?.let { entry -> portableLock(JSONObject(entry.keyRef)) })
                    .put("color", it.color).put("position", it.position).put("deleted", it.deletedAt)
            }
            val tables = db.versions().sheets()
            val locks = lockedTables()
            val root = JSONObject().put("folders", JSONArray(folders)).put("settings", settings)
                .put("count", tables.size).put("key", key?.let { Base64.encodeToString(it, Base64.NO_WRAP) })
            val header = pack(root.toString().toByteArray(), password)
            out.writeInt(PAGED_VERSION)
            out.writeInt(header.size)
            out.write(header)
            tables.forEach { sheet ->
                require(demo == null || sheet.folderId != demo)
                val table = JSONObject().put("name", sheet.name).put("parent", sheet.folderId)
                    .put("createdAt", sheet.createdAt).put("updatedAt", sheet.updatedAt)
                    .put("position", sheet.position).put("deleted", sheet.deletedAt)
                table.put("lock", locks[sheet.id]?.let(::portableLock))
                table.writePoints(prefs, sheet.id)
                ArchiveWriter(db, files, records, out).write(sheet.id, table)
            }
            out.flush()
        }
    }

    private fun folders(data: List<JSONObject>): Map<Long, Long> {
        val children = data.groupBy { it.optional("parent") }
        val mapped = mutableMapOf<Long, Long>()
        val pending = children[null].orEmpty().toMutableList()
        var i = 0
        while (i < pending.size) {
            val item = pending[i++]
            val id = item.number("id")
            require(id > 0 && id !in mapped)
            val color = item.number("color")
            require(color in 0L until palette.size.toLong())
            val parent = item.optional("parent")?.let(mapped::getValue)
            val folder = Folder(
                item.getString("name").validTitle(),
                parent,
                color.toInt(),
                item.number("position"),
                item.optional("deleted")
            )
            mapped[id] = db.library().add(folder)
            if (item.has("lock")) {
                val record = portableLock(JSONObject(item.getString("lock")))
                db.locks().add(FolderLock(mapped.getValue(id), record))
            }
            pending.addAll(children[id].orEmpty())
        }
        require(mapped.size == data.size)
        return mapped
    }

    suspend fun restore(stream: InputStream, password: String): Boolean {
        val input = DataInputStream(stream.buffered())
        input.mark(4)
        val version = input.readInt()
        val current = version == STREAM_VERSION || version == PAGED_VERSION
        val data = if (current) {
            val length = input.readInt()
            require(length in 37..LIMIT)
            ByteArray(length).also { input.readFully(it) }
        } else {
            input.reset()
            input.bounded()
        }
        val root = parseDocument(unpack(data, password))
        val key = if (current && password.isNotEmpty()) {
            Base64.decode(root.getString("key"), Base64.NO_WRAP).also { require(it.size == 32) }
        } else {
            null
        }
        val records = Records(key, version)
        val settings = root.getJSONObject("settings")
        val theme = Appearance.valueOf(settings.getString("theme"))
        val prefs = displaySettings(settings).toMutableMap()
        settings.readPoints(prefs)
        Importer(context, db).atomic {
            val demo = db.rows().example()?.folderId
            require(db.versions().sheets().isEmpty() && db.catalogRows().tree().all { it.id == demo })
            val nodes = root.getJSONArray("folders").objects()
            val mapping = folders(nodes)
            restoreLayouts(nodes, mapping, prefs)
            val count = if (current) root.getInt("count") else root.getJSONArray("tables").length()
            require(count in 0..100000)
            repeat(count) { index ->
                val it = if (current) {
                    parseDocument(records.read(input))
                } else {
                    root.getJSONArray("tables").getJSONObject(index)
                }
                val sheet = it.restoreSheet(mapping)
                val ids = if (version == PAGED_VERSION) {
                    ArchiveReader(db, this, records, input).read(it, sheet)
                } else {
                    val rows = it.getJSONArray("rows")
                    listOf(
                        insert(it.group(""), sheet) { row ->
                            if (current && rows.getJSONObject(row).optBoolean("portrait")) records.read(input) else null
                        }
                    )
                }
                applyTableSettings(it, ids, prefs)
            }
            require(input.read() == -1)
            db.stageSettings(prefs, theme)
        }
        return runCatching { db.finishSettings(context) }.isSuccess
    }

    private fun applyTableSettings(table: JSONObject, ids: List<Long>, prefs: MutableMap<String, Int>) {
        ids.forEach { id ->
            if (table.has("lock")) {
                val record = portableLock(JSONObject(table.getString("lock")))
                db.locks().insertExtra(ExtraLock(-id, record))
            }
            table.readPoints(prefs, id)
        }
    }
}

private fun JSONObject.restoreSheet(mapping: Map<Long, Long>) = Sheet(
    getString("name").validTitle(),
    optional("parent")?.let(mapping::getValue),
    number("createdAt"),
    number("updatedAt"),
    number("position"),
    optional("deleted")
)

private fun displaySettings(settings: JSONObject) = keys.associateWith { key ->
    val limit = if (key in listOf("sorttrue", "sortfalse")) Order.entries.lastIndex else 1
    if (key == "ungroup") return@associateWith settings.optInt(key, 0).coerceIn(0, 1)
    settings.number(key).also { require(it in 0L..limit.toLong()) }.toInt()
}

private fun restoreLayouts(nodes: List<JSONObject>, mapping: Map<Long, Long>, prefs: MutableMap<String, Int>) {
    nodes.forEach { node ->
        val id = mapping.getValue(node.number("id"))
        prefs[gridKey(true, id)] = if (node.optBoolean("foldersGrid", true)) 1 else 0
        prefs[gridKey(false, id)] = if (node.optBoolean("tablesGrid", false)) 1 else 0
    }
}
