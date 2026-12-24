package ru.dram.tabel.nativeapp

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.sqlite.db.SimpleSQLiteQuery
import org.json.JSONArray
import org.json.JSONObject
import ru.dram.tabel.nativeapp.ranking.Mark
import ru.dram.tabel.nativeapp.ranking.POINT_LIMIT
import ru.dram.tabel.nativeapp.ranking.defaults
import ru.dram.tabel.nativeapp.ranking.rankingBlanks
import ru.dram.tabel.nativeapp.storage.EntryDao
import ru.dram.tabel.nativeapp.storage.Sheet

private const val PREFIX = "points/"

internal fun pointKey(id: Long?, index: Int) = PREFIX + (id ?: 0L) + "/" + index

internal fun Preferences.points(id: Long? = null): List<Int> = Mark.entries.map {
    this[intPreferencesKey(pointKey(id, it.ordinal))]
        ?: this[intPreferencesKey(pointKey(null, it.ordinal))] ?: it.points
}

internal fun MutablePreferences.clearPoints() {
    asMap().keys.filter { it.name.startsWith(PREFIX) }.forEach { remove(intPreferencesKey(it.name)) }
}

private val itemKey = Regex("(points|gridtrue|gridfalse)/([0-9]+)(?:/[0-9]+)?")

/** Removes points and layouts of deleted tables and folders. Zero is the key of common points. */
internal fun MutablePreferences.keepOnly(sheets: Set<Long>, folders: Set<Long>) {
    asMap().keys.forEach { key ->
        val (kind, id) = itemKey.matchEntire(key.name)?.destructured ?: return@forEach
        val owner = id.toLong()
        val alive = if (kind == "points") owner == 0L || owner in sheets else owner in folders
        if (!alive) remove(key)
    }
}

internal fun MutablePreferences.savePoints(id: Long?, values: List<Int>, inherit: Boolean = false) {
    require(values.size == defaults.size && values.all { it in -POINT_LIMIT..POINT_LIMIT })
    values.forEachIndexed { index, value ->
        val key = intPreferencesKey(pointKey(id, index))
        if (inherit && id != null) remove(key) else this[key] = value
    }
}

@Suppress("MagicNumber") // Seven columns in Mark order.
internal fun EntryDao.cards(sheets: List<Sheet>, prefs: Preferences, closed: Set<Long> = emptySet()): List<CardData> {
    val counts = sheets.map { it.id }.chunked(SQL_BATCH).flatMap { sizes(it) }.associate { it.sheetId to it.total }
    val global = prefs.points()
    val eligible = sheets.filter { -it.id !in closed && (counts[it.id] ?: 0) > 0 }
    val previews = eligible.chunked(PREVIEW_BATCH).flatMap { batch ->
        previews(previewQuery(batch.associate { it.id to prefs.points(it.id) }))
    }.groupBy({ it.sheetId }, { it.entry })
    return sheets.map { sheet ->
        val id = sheet.id
        if (-id in closed) return@map CardData(sheet, emptyList(), 0, closed = true)
        val p = if (prefs[intPreferencesKey(pointKey(id, 0))] == null) global else prefs.points(id)
        val count = counts[id] ?: 0
        val rows = previews[id].orEmpty()
        CardData(sheet, rows, count, p)
    }
}

internal fun JSONObject.writePoints(prefs: Preferences, id: Long? = null) {
    if (id == null || prefs[intPreferencesKey(pointKey(id, 0))] != null) {
        put("points", JSONArray(prefs.points(id)))
    }
}

internal fun JSONObject.readPoints(target: MutableMap<String, Int>, id: Long? = null) {
    parsedPoints()?.forEachIndexed { index, value -> target[pointKey(id, index)] = value }
}

internal fun JSONObject.parsedPoints(): List<Int>? {
    if (!has("points")) return null
    val array = getJSONArray("points")
    require(array.length() == defaults.size)
    return defaults.indices.map { index ->
        val value = array.get(index).toString().toInt()
        require(value in -POINT_LIMIT..POINT_LIMIT)
        value
    }
}

// Nine bind arguments per sheet. Compound SELECT works on Android 8 without window functions.
private const val PREVIEW_BATCH = 32
private const val PREVIEW_SQL =
    "SELECT * FROM (SELECT p.sheetId, p.name, g.* FROM participants p JOIN grades g ON g.participantId=p.id " +
        "WHERE p.sheetId=? ORDER BY CASE WHEN length(trim(p.name,?))=0 AND five+four+three+two+one+late+absent=0 " +
        "THEN 1 ELSE 0 END, (?*five+?*four+?*three+?*two+?*one+?*late+?*absent) DESC, p.position, p.id LIMIT 3)"

internal fun previewQuery(weights: Map<Long, List<Int>>): SimpleSQLiteQuery {
    val args = mutableListOf<Any>()
    val query = weights.entries.joinToString(" UNION ALL ") { (id, points) ->
        args.add(id)
        args.add(rankingBlanks)
        args.addAll(points)
        PREVIEW_SQL
    }
    return SimpleSQLiteQuery(query, args.toTypedArray())
}
