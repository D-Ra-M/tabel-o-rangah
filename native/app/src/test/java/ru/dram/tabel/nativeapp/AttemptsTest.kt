package ru.dram.tabel.nativeapp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.dram.tabel.nativeapp.security.Attempts

class AttemptsTest {
    private val second = 1000L

    private fun Attempts.fail(times: Int, boot: Int = 1, now: Long = 0) =
        (1..times).fold(this) { state, _ -> state.failed(boot, now) }

    @Test
    fun fifthFailureStartsThePause() {
        assertEquals(0L, Attempts().fail(4).remaining(1, 0))
        val blocked = Attempts().fail(5, now = 100 * second)
        assertEquals(30 * second, blocked.remaining(1, 100 * second))
        assertEquals(second, blocked.remaining(1, 129 * second))
        assertEquals(0L, blocked.remaining(1, 130 * second))
    }

    @Test
    fun restartDoesNotShortenThePause() {
        val blocked = Attempts().fail(5, now = 100 * second)
        assertEquals(25 * second, blocked.remaining(2, 5 * second))
        assertEquals(0L, blocked.remaining(2, 30 * second))
        assertEquals(0L, blocked.remaining(2, 110 * second))
    }

    @Test
    fun everyNextPauseIsLongerUpToTheLimit() {
        val pauses = generateSequence(Attempts().fail(5)) { it.fail(5) }.take(8).map { it.remaining(1, 0) / second }
        assertEquals(listOf(30L, 60L, 120L, 240L, 480L, 900L, 900L, 900L), pauses.toList())
    }

    @Test
    fun messageNamesTheRealPause() {
        assertEquals("Повторите через 30 сек.", waitText(30 * second))
        assertEquals("Повторите через 1 сек.", waitText(1))
        assertEquals("Повторите через 2 мин.", waitText(61 * second))
        assertTrue(waitText(900 * second).contains("15 мин."))
    }
}
