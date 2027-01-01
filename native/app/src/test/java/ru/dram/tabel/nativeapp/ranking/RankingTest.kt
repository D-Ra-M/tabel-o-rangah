package ru.dram.tabel.nativeapp.ranking

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class RankingTest {
    @Test
    fun countFormats() {
        for (text in listOf(null, "", "0", "00,00")) assertEquals(0, parseCount(text))
        for (text in listOf("001", "1.00", " 1,0 ", "\uFEFF1")) assertEquals(1, parseCount(text))
        assertEquals(MAX_COUNT, parseCount("9999"))
        for (text in listOf(" ", "-1", "1.2", "1e2", "+2", "10000", "9".repeat(100), "NaN", "1.")) {
            assertNull(text, parseCount(text))
        }
    }

    @Test
    fun allWeightsAndCounts() {
        val weights = listOf(10, 8, 5, -1, -2, -1, -2)
        for ((i, weight) in weights.withIndex()) {
            val result = calculate("", List(weights.size) { if (it == i) 1 else 0 })
            assertEquals(Result(if (i < 5) 1 else 0, weight, false), result)
        }
    }

    @Test
    fun boundaries() {
        val high = MAX_COUNT
        assertEquals(Result(29997, 229977, false), calculate("", listOf(high, high, high, 0, 0, 0, 0)))
        assertEquals(Result(19998, -59994, false), calculate("", listOf(0, 0, 0, high, high, high, high)))
        for (n in listOf(-1, high + 1, Int.MAX_VALUE)) {
            assertThrows(IllegalArgumentException::class.java) { calculate("", Mark.entries.map { n }) }
        }
        assertThrows(IllegalArgumentException::class.java) { calculate("", emptyList()) }
    }

    @Test
    fun tiesUseOriginalOrderAndSkipPlaces() {
        val ranked = rank(listOf(8, 10, 8, 1).map { Result(1, it, false) })
        assertEquals(listOf(1, 0, 2, 3), ranked.map { it.index })
        assertEquals(listOf(1, 2, 2, 4), ranked.map { it.place })
        assertEquals(listOf(1, 2, 2, 0), ranked.map { it.medal })
    }

    @Test
    fun blanksFollowNegativeScores() {
        val zeros = Mark.entries.map { 0 }
        val blank = calculate("\u00A0 ", zeros)
        val ranked = rank(listOf(blank, calculate("А", zeros), Result(0, -1, false), blank))
        assertEquals(listOf(1, 2, 0, 3), ranked.map { it.index })
        assertEquals(listOf(1, 2, 3, 4), ranked.map { it.place })
        assertEquals(listOf(1, 2, 0, 0), ranked.map { it.medal })
        assertEquals(emptyList<Standing>(), rank(emptyList()))
    }

    @Test
    fun largeRankingMatchesReferenceIncludingZeroFirstAndExtremeWeights() {
        val random = kotlin.random.Random(83)
        val max = MAX_COUNT * POINT_LIMIT * Mark.entries.size
        for (size in listOf(1000, 10000)) {
            val rows = List(size) { i ->
                if (i % 19 == 0) Result(0, random.nextInt(), true) else Result(1, random.nextInt(-50, 51), false)
            } + listOf(
                Result(1, -max, false), Result(1, max, false),
                Result(1, Int.MIN_VALUE, false), Result(1, Int.MAX_VALUE, false)
            )
            val expected = rows.indices.sortedWith(
                compareBy<Int> { rows[it].empty }.thenByDescending { rows[it].score }.thenBy { it }
            )
            assertEquals(expected, rank(rows).map { it.index })
        }
        assertEquals(1, rank(listOf(Result(0, 0, false))).single().place)
    }
}
