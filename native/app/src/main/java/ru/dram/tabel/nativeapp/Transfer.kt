@file:Suppress("MagicNumber")

package ru.dram.tabel.nativeapp

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.room.withTransaction
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject
import ru.dram.tabel.nativeapp.security.PrivateFiles
import ru.dram.tabel.nativeapp.storage.Folder
import ru.dram.tabel.nativeapp.storage.Sheet
import ru.dram.tabel.nativeapp.storage.TabelDatabase

private val keys = listOf("viewTab", "sortTab") +
    listOf("sort", "grid", "reverse").flatMap { listOf(it + "true", it + "false") }

private fun JSONObject.number(key: String) = get(key).toString().toLong()
private fun JSONObject.optional(key: String) = if (has(key)) number(key) else null
private fun JSONArray.objects() = List(length()) { getJSONObject(it) }

internal class Transfer(private val context: Context, private val db: TabelDatabase) {
    suspend fun export(password: String): ByteArray {
        val prefs = context.catalog.data.first()
        val settings = JSONObject().put("theme", Appearance.read(context.settings.data.first()[themeKey]).name)
        keys.forEach { settings.put(it, prefs.value(it)) }
        val files = PrivateFiles(context)
        val root = db.withTransaction {
            val demo = db.rows().example()?.folderId
            val folders = db.catalogRows().tree().filter { it.id != demo }.map {
                require(db.locks().read(it.id) == null)
                JSONObject().put("id", it.id).put("name", it.name).put("parent", it.parentId)
                    .put("color", it.color).put("position", it.position).put("deleted", it.deletedAt)
            }
            val budget = Budget()
            val tables = db.versions().sheets().map {
                require(demo == null || it.folderId != demo)
                db.document(it, files, budget).put("parent", it.folderId)
                    .put("position", it.position).put("deleted", it.deletedAt)
            }
            JSONObject().put("folders", JSONArray(folders)).put("tables", JSONArray(tables)).put("settings", settings)
        }
        return pack(root.toString().toByteArray(), password)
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
            pending.addAll(children[id].orEmpty())
        }
        require(mapped.size == data.size)
        return mapped
    }

    suspend fun restore(data: ByteArray, password: String): Boolean {
        val root = parseDocument(unpack(data, password))
        val settings = root.getJSONObject("settings")
        val theme = Appearance.valueOf(settings.getString("theme"))
        val prefs = keys.associateWith { key ->
            val limit = if (key in listOf("sorttrue", "sortfalse")) Order.entries.lastIndex else 1
            settings.number(key).also { require(it in 0L..limit.toLong()) }.toInt()
        }
        Importer(context, db).atomic {
            val demo = db.rows().example()?.folderId
            require(db.versions().sheets().isEmpty() && db.catalogRows().tree().all { it.id == demo })
            val mapping = folders(root.getJSONArray("folders").objects())
            root.getJSONArray("tables").objects().forEach {
                val group = it.group("")
                val sheet = Sheet(
                    group.title,
                    it.optional("parent")?.let(mapping::getValue),
                    it.number("createdAt"),
                    it.number("updatedAt"),
                    it.number("position"),
                    it.optional("deleted")
                )
                insert(group, sheet)
            }
        }
        return runCatching {
            context.catalog.edit { values -> prefs.forEach { values[intPreferencesKey(it.key)] = it.value } }
            context.settings.edit { it[themeKey] = theme.name }
        }.isSuccess
    }
}
