package com.wdiodemoapp.testshared

import androidx.test.platform.app.InstrumentationRegistry
import com.wdiodemoapp.uiidentifiers.DeepLinkRoutes

/**
 * Runtime test configuration with optional InstrumentationRegistry overrides.
 */
object TestConfig {
    private fun arg(key: String, default: String): String =
        InstrumentationRegistry.getArguments().getString(key)?.takeIf { it.isNotBlank() } ?: default

    val packageName: String get() = arg("targetPackage", "com.wdiodemoapp")
    val deepLinkScheme: String get() = arg("deepLinkScheme", DeepLinkRoutes.SCHEME_URI)

    val uiTimeoutMs: Long = 10_000L
    val dialogTimeoutMs: Long = 11_000L
    val processKillTimeoutMs: Long = 12_000L

    /** Run `@Quarantined` tests instead of skipping them. */
    val includeQuarantined: Boolean
        get() = arg("includeQuarantined", "false").equals("true", ignoreCase = true)

    /** Override the retry count for `@Flaky` tests (0 keeps the annotation value). */
    val flakeRetries: Int
        get() = arg("flakeRetries", "0").toIntOrNull()?.coerceAtLeast(0) ?: 0

    // Kept for existing callers; new tests should use TestData.user().
    const val TEST_EMAIL = TestData.DEFAULT_EMAIL
    const val TEST_PASSWORD = TestData.DEFAULT_PASSWORD
}
