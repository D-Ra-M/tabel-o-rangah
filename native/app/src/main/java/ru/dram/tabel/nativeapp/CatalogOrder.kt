package ru.dram.tabel.nativeapp

import android.content.Context
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.catch
import ru.dram.tabel.nativeapp.storage.Folder
import java.io.IOException

internal const val SQL_BATCH = 500
internal enum class Operation { Move, Trash, Restore, Erase }

internal fun totals(tree: List<Folder>, parents: List<Long>): Map<Long, String> {
    val children = tree.groupBy { it.parentId }
    val counts = parents.groupingBy { it }.eachCount().toMutableMap()
    val sub = mutableMapOf<Long, Int>()
    val work = children[null].orEmpty().toMutableList()
    var i = 0
    while (i < work.size) work.addAll(children[work[i++].id].orEmpty())
    for (node in work.asReversed()) {
        val parent = node.parentId ?: continue
        sub[parent] = sub.getOrDefault(parent, 0) + 1 + sub.getOrDefault(node.id, 0)
        counts[parent] = counts.getOrDefault(parent, 0) + counts.getOrDefault(node.id, 0)
    }
    return work.associate { it.id to "Папок ${sub[it.id] ?: 0} · Таблиц ${counts[it.id] ?: 0}" }
}

internal enum class Order(val label: String) {
    Updated("По изменению"), Created("По дате"), Name("По названию"), Manual("")
}

internal data class Item(
    val id: Long,
    val name: String,
    val folder: Folder? = null,
    val card: CardData? = null,
    val lastActivity: Long? = null,
)

internal data class Layout(val grid: Boolean, val order: Order, val reverse: Boolean) {
    fun arrange(items: List<Item>): List<Item> {
        val sorted = when (order) {
            Order.Name -> items.sortedBy { it.name.lowercase() }
            Order.Updated -> items.sortedByDescending { it.card?.sheet?.updatedAt ?: it.lastActivity ?: it.id }
            Order.Created -> items.sortedByDescending { it.card?.sheet?.createdAt ?: it.id }
            Order.Manual -> items
        }
        return if (reverse && order != Order.Manual) sorted.asReversed() else sorted
    }
}

/** A damaged settings file is replaced with defaults. Tables are stored separately. */
internal val defaultSettings = ReplaceFileCorruptionHandler { emptyPreferences() }

internal val Context.catalog by preferencesDataStore("catalog", corruptionHandler = defaultSettings)

internal class Display(context: Context) {
    private val store = context.catalog
    val values = store.data.catch {
        if (it !is IOException) throw it
        emit(emptyPreferences())
    }

    suspend fun applyChanges(changes: Map<String, Int>) {
        store.edit { prefs ->
            changes.forEach { (key, value) -> prefs[intPreferencesKey(key)] = value }
        }
    }
}

internal fun androidx.datastore.preferences.core.Preferences.value(key: String) = this[intPreferencesKey(key)] ?: 0

internal fun gridKey(folder: Boolean, parent: Long?) = if (parent == null) "grid$folder" else "grid$folder/$parent"

internal fun androidx.datastore.preferences.core.Preferences.layout(folder: Boolean, parent: Long? = null): Layout {
    val order = Order.entries[value("sort$folder")]
    return Layout(
        (this[intPreferencesKey(gridKey(folder, parent))] ?: if (folder) 1 else 0) == 1,
        if (folder && this[intPreferencesKey("sorttrue")] == null) Order.Created else order,
        value("reverse$folder") == 1,
    )
}

internal fun reordered(items: List<Item>, id: Long, target: Long): List<Long>? {
    val ids = items.map { it.id }.filter { (it > 0) == (id > 0) }.toMutableList()
    val index = ids.indexOf(target)
    if (index < 0 || id !in ids || target == id) return null
    ids.remove(id)
    ids.add(index, id)
    return ids
}

internal fun groupDays(items: List<Item>, order: Order): Map<String, List<Item>> {
    val format = java.text.SimpleDateFormat("dd.MM.yyyy", java.util.Locale.getDefault())
    return items.groupBy { item ->
        val sheet = item.card?.sheet
        when {
            sheet == null -> ""
            order == Order.Created -> format.format(sheet.createdAt)
            order == Order.Updated -> format.format(sheet.updatedAt)
            else -> ""
        }
    }
}

internal fun destination(current: Long?, next: Long?) = if (current == next) -1L else next
