package ru.dram.tabel.nativeapp

internal const val GRADE_COUNT = 5
internal const val CELL_GAP = 4
internal const val GROUP_GAP = 12
internal const val MIN_CELL = 48
private const val COMPACT_GRADES = 3
private const val TOTAL = GRADE_COUNT + 2

internal fun editorLines(width: Int, minimum: Int): List<IntRange> {
    val cell = minimum.coerceAtLeast(MIN_CELL)
    val capacity = ((width + CELL_GAP) / (cell + CELL_GAP)).coerceAtLeast(1)
    val single = TOTAL * cell + (TOTAL - 2) * CELL_GAP + GROUP_GAP
    if (width >= single) return listOf(0 until TOTAL)
    val gradeColumns = if (capacity >= GRADE_COUNT) GRADE_COUNT else capacity.coerceAtMost(COMPACT_GRADES)
    return listOf(0 until GRADE_COUNT, GRADE_COUNT until TOTAL).flatMap { group ->
        group.chunked(if (group.first == 0) gradeColumns else capacity.coerceAtMost(2)).map { it.first()..it.last() }
    }
}

internal fun cellDescription(index: Int, label: String) = when (index) {
    GRADE_COUNT -> "Опоздание"
    TOTAL - 1 -> "Не был"
    else -> "Оценка $label"
}

internal fun placeText(row: EditorRow) = "№ " + (row.standing?.place ?: "–")

internal fun countText(row: EditorRow) = "Оценок ${row.result.count}"

internal fun scoreText(row: EditorRow) = "Баллы ${row.result.score}"

internal fun removalTitle(count: Int, clear: Boolean) = when {
    clear -> "Очистить таблицу"
    count == 1 -> "Удалить строку"
    else -> "Удалить строки"
}

internal fun removalMessage(count: Int, clear: Boolean): String {
    val plural = "Строки и их фотографии будут удалены безвозвратно."
    return when {
        clear -> plural
        count == 1 -> "Строка и её фотография будут удалены безвозвратно."
        else -> "Выбрано $count. $plural"
    }
}

internal fun showAttendanceHint(lines: List<IntRange>, active: Int?) =
    lines.size == 1 && (active ?: -1) >= GRADE_COUNT
