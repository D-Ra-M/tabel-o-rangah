@file:Suppress("MagicNumber")

package ru.dram.tabel.nativeapp

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import ru.dram.tabel.nativeapp.storage.Counts
import ru.dram.tabel.nativeapp.storage.SavedRow
import java.net.URI
import java.util.zip.ZipInputStream

private typealias Parts = Map<String, ByteArray>
private typealias Cells = MutableMap<Int, String>
private val headers = setOf("имя", "фио", "ф.и.о.", "фамилия", "фамилия имя", "фамилия, имя", "ученик")

private fun ByteArray.tags(block: XmlPullParser.() -> Unit) {
    val parser = Xml.newPullParser()
    parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
    parser.setInput(inputStream(), null)
    while (parser.nextToken() != XmlPullParser.END_DOCUMENT) {
        require(parser.eventType != XmlPullParser.DOCDECL && parser.depth <= 64)
        if (parser.eventType == XmlPullParser.START_TAG) parser.block()
    }
}

private fun XmlPullParser.attr(key: String) =
    (0 until attributeCount).firstOrNull { getAttributeName(it) == key }?.let { getAttributeValue(it) }.orEmpty()

private fun Parts.links(path: String): Map<String, String> {
    val links = mutableMapOf<String, String>()
    val rel = path.substringBeforeLast('/') + "/_rels/" + path.substringAfterLast('/') + ".rels"
    get(rel)?.tags {
        if (name == "Relationship" && attr("TargetMode") != "External") {
            links[attr("Id")] = URI("/$path").resolve(attr("Target")).normalize().path.removePrefix("/")
        }
    }
    return links
}

private fun Parts.images(path: String): Map<Int, ByteArray> {
    val images = mutableMapOf<Int, ByteArray>()
    val targets = links(path)
    getValue(path).tags {
        if (name == "drawing") {
            val drawing = targets.getValue(attr("id"))
            val media = links(drawing)
            var start = false
            var row = 0
            getValue(drawing).tags {
                when (name) {
                    "from" -> start = true
                    "row" -> if (start) {
                        row = nextText().toInt() + 1
                        start = false
                    }
                    "blip" -> images[row] = getValue(media.getValue(attr("embed")))
                }
            }
        }
    }
    return images
}

private fun ByteArray.cells(strings: List<String>, budget: Budget): Map<Int, Cells> {
    val rows = sortedMapOf<Int, Cells>()
    var col = 0
    var row = 0
    var type = ""
    val fragments = mutableMapOf<Pair<Int, Int>, StringBuilder>()
    tags {
        when (name) {
            "c" -> {
                val ref = attr("r")
                val letters = ref.takeWhile { it in 'A'..'Z' }
                require(letters.length in 1..3)
                col = letters.fold(0) { n, ch -> n * 26 + (ch - 'A') + 1 }
                row = ref.drop(letters.length).toInt()
                type = attr("t")
            }
            "v", "t" -> {
                val raw = nextText()
                if (type == "inlineStr") {
                    budget.spend(100 + raw.length * 2)
                    fragments.getOrPut(row to col) { StringBuilder() }.append(raw)
                    return@tags
                }
                val value = if (type == "s") strings[raw.trim().toInt()] else raw.trim()
                budget.spend(100 + value.length * 2)
                rows.getOrPut(row) { mutableMapOf() }[col] = value
            }
        }
    }
    fragments.forEach { (key, text) ->
        rows.getOrPut(key.first) { mutableMapOf() }[key.second] = text.toString().trim()
    }
    return rows
}

private fun Cells.columns(first: Int): List<Int> {
    val labels = listOf("5", "4", "3", "2", "1", "0", "н")
    val explicit = labels.map { label ->
        entries.firstOrNull {
            it.key > first && it.value.lowercase().replace("о", "0").replace("n", "н") == label
        }?.key
    }
    return if (explicit.all { it == null }) labels.indices.map { first + 2 + it } else explicit.map { it ?: -1 }
}

private class Block(val name: String, val column: Int, val scores: List<Int>) {
    val rows = mutableListOf<SavedRow>()
    val photos = mutableMapOf<Int, ByteArray>()
    fun append(cells: Cells, image: ByteArray?, budget: Budget) {
        val person = cells[column].orEmpty()
        if (person.isBlank() && image == null && scores.none { cells[it]?.isNotBlank() == true }) return
        require(person.length <= PERSON_LIMIT)
        val v = scores.map { grade(cells[it].orEmpty()) }
        if (image != null) {
            budget.spend(image.size)
            photos[rows.size] = image
        }
        rows.add(SavedRow(person, Counts(v[0], v[1], v[2], v[3], v[4], v[5], v[6]), null))
    }
}

private fun Parts.blocks(path: String, title: String, strings: List<String>, budget: Budget): List<Group> {
    val rows = getValue(path).cells(strings, budget)
    val images = images(path)
    val blocks = mutableListOf<Block>()
    rows.forEach { (number, cells) ->
        val first = cells.entries.firstOrNull { it.value.lowercase() in headers }?.key
        if (first != null) {
            val label = rows[number - 1]?.values?.singleOrNull()?.takeIf { it.isNotBlank() } ?: title
            blocks.add(Block(label.take(NAME_LIMIT), first, cells.columns(first)))
        } else if (rows[number + 1]?.values?.none { it.lowercase() in headers } != false || cells.size > 1) {
            blocks.lastOrNull()?.append(cells, images[number], budget)
        }
    }
    return blocks.map { Group(it.name, it.rows, it.photos) }
}

internal fun workbook(bytes: ByteArray): List<Group> = workbook(bytes.inputStream(), importCapacity())

internal fun workbook(source: java.io.InputStream, capacity: Int): List<Group> {
    val parts = mutableMapOf<String, ByteArray>()
    var left = capacity * 2
    ZipInputStream(source).use { zip ->
        var entry = zip.nextEntry
        while (entry != null) {
            require(parts.size < 1024 && entry.name !in parts)
            val data = zip.bounded(left)
            left -= data.size
            parts[entry.name] = data
            entry = zip.nextEntry
        }
    }
    val strings = mutableListOf<String>()
    parts["xl/sharedStrings.xml"]?.tags {
        when (name) {
            "si" -> strings.add("")
            "t" -> strings[strings.lastIndex] += nextText()
        }
    }
    val book = "xl/workbook.xml"
    val targets = parts.links(book)
    val result = mutableListOf<Group>()
    val budget = Budget(capacity)
    parts.getValue(book).tags {
        if (name == "sheet") {
            result.addAll(parts.blocks(targets.getValue(attr("id")), attr("name"), strings, budget))
        }
    }
    require(result.isNotEmpty())
    return result
}
