package com.wdiodemoapp.testshared

import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.json.JSONObject
import org.junit.runner.Description
import org.junit.runner.notification.RunListener

/**
 * Writes per-test wall-clock durations as JSON lines.
 *
 * AndroidJUnitRunner's raw `am instrument -r` output has no per-test timing, so
 * the direct-APK CI path installs this listener with
 * `-e listener com.wdiodemoapp.testshared.TimingRunListener`.  The file lives
 * under the *test* package's external files dir, which `clearPackageData` does
 * not touch (it clears the app under test), and is pulled by
 * `scripts/run-prebuilt-tests.sh` after the run.
 */
class TimingRunListener : RunListener() {

    private val startedAt = mutableMapOf<String, Long>()

    override fun testStarted(description: Description) {
        startedAt[key(description)] = System.nanoTime()
    }

    override fun testFinished(description: Description) {
        val start = startedAt.remove(key(description)) ?: return
        val seconds = (System.nanoTime() - start) / 1_000_000_000.0
        // Timing is diagnostic only; never let a write failure fail a test.
        runCatching { append(description, seconds) }
    }

    private fun append(description: Description, seconds: Double) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val root = instrumentation.context.getExternalFilesDir(null)
            ?: instrumentation.context.filesDir
        val dir = File(root, "timings")
        if (!dir.isDirectory && !dir.mkdirs()) return

        val record = JSONObject()
            .put("classname", description.className ?: "")
            .put("name", description.methodName ?: description.displayName)
            .put("time", seconds)
        File(dir, FILE_NAME).appendText(record.toString() + "\n")
    }

    private fun key(description: Description): String =
        "${description.className}#${description.methodName}"

    private companion object {
        const val FILE_NAME = "timings.jsonl"
    }
}
