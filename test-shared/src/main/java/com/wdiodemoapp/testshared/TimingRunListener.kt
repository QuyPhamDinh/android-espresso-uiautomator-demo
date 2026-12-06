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
 * under the *test* package's files dir, which `clearPackageData` does not touch
 * (it clears the app under test).  It is written to both internal and external
 * storage so `scripts/run-prebuilt-tests.sh` can read it with `run-as` on
 * devices where scoped storage blocks `adb pull` from `Android/data`.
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
        val context = InstrumentationRegistry.getInstrumentation().context
        val record = JSONObject()
            .put("classname", description.className ?: "")
            .put("name", description.methodName ?: description.displayName)
            .put("time", seconds)
        val line = record.toString() + "\n"

        // Internal storage is always available to `run-as`; external storage is
        // kept as a fallback for devices where `adb pull` is permitted.
        listOfNotNull(context.filesDir, context.getExternalFilesDir(null))
            .distinct()
            .forEach { root ->
                runCatching {
                    val dir = File(root, "timings")
                    if (!dir.isDirectory && !dir.mkdirs()) return@runCatching
                    File(dir, FILE_NAME).appendText(line)
                }
            }
    }

    private fun key(description: Description): String =
        "${description.className}#${description.methodName}"

    private companion object {
        const val FILE_NAME = "timings.jsonl"
    }
}
