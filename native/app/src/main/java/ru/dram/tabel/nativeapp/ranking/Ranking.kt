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

/** An empty cell contributes zero. Invalid input must not replace the previous value. */
fun parseCount(raw: String?): Int? {
    if (raw.isNullOrEmpty()) return 0
    val text = raw.trim { it.isBlankInTable() }
    return text.takeIf { wholeNumber.matches(it) }
        ?.takeWhile { it in '0'..'9' }?.toIntOrNull()?.takeIf { it <= MAX_COUNT }
}

data class Result(val count: Int, val score: Int, val empty: Boolean)

fun calculate(name: String, counts: List<Int>): Result {
    require(counts.size == Mark.entries.size)
    var count = 0
    var score = 0
    var empty = name.all { it.isBlankInTable() }
    for (mark in Mark.entries) {
        val value = counts[mark.ordinal]
        require(value in 0..MAX_COUNT) { "Invalid count for $mark" }
        if (value != 0) empty = false
        if (mark.isGrade) count += value
        score += value * mark.points
    }
    return Result(count, score, empty)
}

data class Standing(val index: Int, val place: Int, val medal: Int, val result: Result)

fun rank(results: List<Result>): List<Standing> {
    val order = results.indices.sortedWith(
        compareBy<Int> { results[it].empty }.thenByDescending { results[it].score }.thenBy { it },
    )
    var previous: Int? = null
    var place = 0
    return order.mapIndexed { position, index ->
        val result = results[index]
        if (result.empty || result.score != previous) place = position + 1
        previous = result.score
        val medal = if (!result.empty && place <= MEDAL_PLACES) place else 0
        Standing(index, place, medal, result)
    }
}
