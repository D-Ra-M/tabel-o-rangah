package ru.dram.tabel.nativeapp.ranking

const val MAX_COUNT = 9_999
private const val MEDAL_PLACES = 3

@Suppress("MagicNumber") // Each enum entry defines the scoring weight for that mark.
enum class Mark(val points: Int, val isGrade: Boolean = true) {
    Five(10),
    Four(8),
    Three(5),
    Two(-1),
    One(-2),
    Late(-1, false),
    Absent(-2, false),
}

private val wholeNumber = Regex("[0-9]+(?:[.,]0+)?")

// Matches ECMAScript trim, including BOM and excluding control separators.
private fun Char.isBlankInTable() = this == '\uFEFF' || this in '\t'..'\r' || Character.isSpaceChar(this)

val rankingBlanks = (Char.MIN_VALUE..Char.MAX_VALUE).filter { it.isBlankInTable() }.joinToString("")

/** An empty cell contributes zero. Invalid input must not replace the previous value. */
fun parseCount(raw: String?): Int? {
    if (raw.isNullOrEmpty()) return 0
    val text = raw.trim { it.isBlankInTable() }
    return text.takeIf { wholeNumber.matches(it) }
        ?.takeWhile { it in '0'..'9' }?.toIntOrNull()?.takeIf { it <= MAX_COUNT }
}

data class Result(val count: Int, val score: Int, val empty: Boolean)

const val POINT_LIMIT = 9_999
val defaults = Mark.entries.map { it.points }

fun calculate(name: String, counts: List<Int>, points: List<Int> = defaults): Result {
    require(points.size == Mark.entries.size)
    require(counts.size == Mark.entries.size)
    var count = 0
    var score = 0
    var empty = name.all { it.isBlankInTable() }
    for (mark in Mark.entries) {
        val value = counts[mark.ordinal]
        require(value in 0..MAX_COUNT) { "Invalid count for $mark" }
        if (value != 0) empty = false
        if (mark.isGrade) count += value
        val weight = points[mark.ordinal]
        require(weight in -POINT_LIMIT..POINT_LIMIT)
        score += value * weight
    }
    return Result(count, score, empty)
}

data class Standing(val index: Int, val place: Int, val medal: Int, val result: Result)

fun rank(results: List<Result>): List<Standing> {
    // Signed sort puts non-empty rows first. The next 32 bits encode descending signed scores,
    // followed by the original 31-bit index for stable ties.
    val order = LongArray(results.size) { index ->
        val row = results[index]
        val group = if (row.empty) 0L else Long.MIN_VALUE
        val score = (row.score xor Int.MAX_VALUE).toUInt().toLong()
        group or (score shl (Int.SIZE_BITS - 1)) or index.toLong()
    }
    order.sort()
    var previous = 0
    var place = 0
    return List(order.size) { position ->
        val index = order[position].toInt() and Int.MAX_VALUE
        val result = results[index]
        if (position == 0 || result.empty || result.score != previous) place = position + 1
        previous = result.score
        val medal = if (!result.empty && place <= MEDAL_PLACES) place else 0
        Standing(index, place, medal, result)
    }
}
