package ru.dram.tabel.nativeapp

import androidx.datastore.preferences.core.mutablePreferencesOf
import org.junit.Assert.assertEquals
import org.junit.Test
import ru.dram.tabel.nativeapp.ranking.MAX_COUNT
import ru.dram.tabel.nativeapp.ranking.POINT_LIMIT
import ru.dram.tabel.nativeapp.ranking.calculate
import ru.dram.tabel.nativeapp.ranking.defaults
import ru.dram.tabel.nativeapp.ranking.rank

class PointsTest {
    @Test
    fun onlyExplicitResetResumesFollowingGlobalScores() {
        val prefs = mutablePreferencesOf()
        prefs.savePoints(1, defaults)
        prefs.savePoints(2, defaults)
        prefs.savePoints(1, defaults, inherit = true)
        val changed = defaults.map { it + 2 }
        prefs.savePoints(null, changed)
        assertEquals(changed, prefs.points(1))
        assertEquals(defaults, prefs.points(2))
    }

    @Test
    fun globalSavePreservesLocalScoresAndAppliesToFutureTables() {
        val prefs = mutablePreferencesOf()
        val local = listOf(-1, 0, 3, 5, 6, 8, 10)
        val global = defaults.map { it + 1 }
        assertEquals(defaults, prefs.points(1))
        prefs.savePoints(1, local)
        assertEquals(local, prefs.points(1))
        assertEquals(defaults, prefs.points(2))
        prefs.savePoints(null, global)
        assertEquals(local, prefs.points(1))
        assertEquals(global, prefs.points(3))
        prefs.savePoints(2, local)
        assertEquals(global, prefs.points())
        assertEquals(local, prefs.points(2))
    }

    @Test
    fun allMarksAffectPointsButAttendanceDoesNotIncreaseGradeCount() {
        val values = listOf(1, 2, 3, 4, 5, -6, -7)
        values.indices.forEach { index ->
            val counts = values.indices.map { if (index == it) 1 else 0 }
            val result = calculate("А", counts, values)
            assertEquals(values[index], result.score)
            assertEquals(if (index < 5) 1 else 0, result.count)
        }
    }

    @Test
    fun changesAffectOrderAndTies() {
        val points = listOf(-5, 1, 1, 0, 0, 0, 0)
        val rows = (0..2).map { i ->
            calculate("А", points.indices.map { if (it == i) 1 else 0 }, points)
        }
        assertEquals(listOf(1, 2, 0), rank(rows).map { it.index })
        assertEquals(listOf(1, 1, 3), rank(rows).map { it.place })
    }

    @Test
    fun maximumDoesNotOverflow() {
        val result = calculate("А", defaults.map { MAX_COUNT }, defaults.map { POINT_LIMIT })
        assertEquals(699860007, result.score)
    }

    @Test(expected = IllegalArgumentException::class)
    fun invalidWeightsRejected() {
        mutablePreferencesOf().savePoints(null, defaults.map { POINT_LIMIT + 1 })
    }
}
