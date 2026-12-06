package com.wdiodemoapp.testshared

import android.util.Log
import org.json.JSONObject
import org.junit.runner.Description
import org.junit.runner.notification.RunListener

/**
 * Emits per-test wall-clock durations as JSON lines on logcat.
 *
 * AndroidJUnitRunner's raw `am instrument -r` output has no per-test timing, so
 * the direct-APK CI path installs this listener with
 * `-e listener com.wdiodemoapp.testshared.TimingRunListener` and reads the
 * `TimingRunListener` logcat tag afterwards.
 *
 * Logcat is used instead of a file because the instrumentation runs in the app
 * under test's process: the test package's files dir is not writable, and
 * Orchestrator's `clearPackageData` deletes the target app's files after every
 * test.  Logcat survives both.
 */
class TimingRunListener : RunListener() {

    private val startedAt = mutableMapOf<String, Long>()

    override fun testStarted(description: Description) {
        startedAt[key(description)] = System.nanoTime()
    }

    override fun testFinished(description: Description) {
        val start = startedAt.remove(key(description)) ?: return
        val seconds = (System.nanoTime() - start) / 1_000_000_000.0
        // Timing is diagnostic only; never let logging fail a test.
        runCatching {
            val record = JSONObject()
                .put("classname", description.className ?: "")
                .put("name", description.methodName ?: description.displayName)
                .put("time", seconds)
            Log.i(TAG, record.toString())
        }
    }

    private fun key(description: Description): String =
        "${description.className}#${description.methodName}"

    private companion object {
        const val TAG = "TimingRunListener"
    }
}
