package com.wdiodemoapp.testshared

import android.util.Log
import org.junit.Assume
import org.junit.AssumptionViolatedException
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement

/**
 * Retry a test when it is marked [Flaky].  The retry count can be overridden
 * from CI with the `flakeRetries` instrumentation argument.
 */
@Target(AnnotationTarget.CLASS, AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.RUNTIME)
annotation class Flaky(val retries: Int = 2, val reason: String = "")

/**
 * Quarantine a known-flaky test.  Quarantined tests are skipped (reported as
 * ignored) unless the run passes `includeQuarantined=true`.
 */
@Target(AnnotationTarget.CLASS, AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.RUNTIME)
annotation class Quarantined(val reason: String = "")

/**
 * JUnit rule implementing [Flaky] retries and [Quarantined] skips.  Add it as
 * the outermost rule so every attempt re-runs the full setup/teardown chain.
 */
class FlakeRule : TestRule {

    override fun apply(base: Statement, description: Description): Statement = object : Statement() {
        override fun evaluate() {
            val quarantine = annotation(description, Quarantined::class.java)
            if (quarantine != null && !TestConfig.includeQuarantined) {
                val reason = quarantine.reason.ifBlank { "known flaky test" }
                Assume.assumeTrue("Quarantined: $reason", false)
            }

            val flaky = annotation(description, Flaky::class.java)
            val retries = when {
                flaky == null -> 0
                TestConfig.flakeRetries > 0 -> TestConfig.flakeRetries
                else -> flaky.retries.coerceAtLeast(0)
            }
            if (retries == 0) {
                base.evaluate()
                return
            }

            var lastFailure: Throwable? = null
            for (attempt in 0..retries) {
                try {
                    base.evaluate()
                    return
                } catch (assumption: AssumptionViolatedException) {
                    throw assumption
                } catch (failure: Throwable) {
                    lastFailure = failure
                    if (attempt < retries) {
                        val reason = flaky?.reason?.takeIf { it.isNotBlank() }
                        Log.w(
                            TAG,
                            "Retrying ${description.className}#${description.methodName} " +
                                "(${attempt + 1}/$retries)${reason?.let { ": $it" } ?: ""}",
                            failure,
                        )
                    }
                }
            }
            throw lastFailure ?: AssertionError("Retry failed without an exception")
        }
    }

    private fun <A : Annotation> annotation(description: Description, type: Class<A>): A? =
        description.getAnnotation(type) ?: description.testClass?.getAnnotation(type)

    private companion object {
        const val TAG = "FlakeRule"
    }
}
