package ru.dram.tabel.nativeapp

import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import org.junit.Assert.assertEquals
import org.junit.Test

class WindowTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    private fun windows(): Int {
        var count = 0
        instrumentation.runOnMainSync {
            val monitor = ActivityLifecycleMonitorRegistry.getInstance()
            count = Stage.entries.filter { it != Stage.DESTROYED }
                .sumOf { monitor.getActivitiesInStage(it).filterIsInstance<MainActivity>().size }
        }
        return count
    }

    // A second window would edit the same table and reject the changes of the first one.
    @Test
    fun fileFromAnotherAppReusesTheWindow() {
        ActivityScenario.launch(MainActivity::class.java).use {
            val context = instrumentation.targetContext
            val file = Uri.parse("content://${context.packageName}.absent/file.json")
            context.startActivity(
                Intent(Intent.ACTION_VIEW).setDataAndType(file, "application/json")
                    .setClass(context, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
            )
            SystemClock.sleep(5_000)
            assertEquals(1, windows())
        }
    }
}
