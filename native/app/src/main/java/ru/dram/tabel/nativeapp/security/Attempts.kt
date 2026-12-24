package ru.dram.tabel.nativeapp.security

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import org.json.JSONObject

private const val LIMIT = 5
private const val FIRST_PAUSE = 30_000L
private const val LONGEST_PAUSE = 900_000L
private const val DOUBLINGS = 5

/** Time since the device started. Unlike the wall clock, the user cannot change it. */
internal class Uptime(val boot: Int, val now: () -> Long = SystemClock::elapsedRealtime)

internal fun Context.uptime() = Uptime(Settings.Global.getInt(contentResolver, Settings.Global.BOOT_COUNT, 0))

/** Every five failures start a pause. Each next pause is twice as long, up to 15 minutes. */
internal data class Attempts(val failures: Int = 0, val rounds: Int = 0, val boot: Int = 0, val since: Long = 0) {
    fun failed(boot: Int, now: Long) = if (failures + 1 < LIMIT) {
        copy(failures = failures + 1)
    } else {
        Attempts(0, rounds + 1, boot, now)
    }

    fun remaining(boot: Int, now: Long): Long {
        if (failures > 0 || rounds == 0) return 0
        val pause = (FIRST_PAUSE shl (rounds - 1).coerceAtMost(DOUBLINGS)).coerceAtMost(LONGEST_PAUSE)
        // The counter restarts with the device, so the whole pause runs again.
        val start = if (boot == this.boot && now >= since) since else 0
        return (start + pause - now).coerceAtLeast(0)
    }
}

internal fun JSONObject.attempts() = Attempts(optInt("failures"), optInt("rounds"), optInt("boot"), optLong("since"))

internal fun JSONObject.put(attempts: Attempts) {
    remove("until")
    put("failures", attempts.failures).put("rounds", attempts.rounds)
    put("boot", attempts.boot).put("since", attempts.since)
}
