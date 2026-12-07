package com.wdiodemoapp.framework.screens

import android.view.View
import android.webkit.WebView
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isAssignableFrom
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.web.assertion.WebViewAssertions.webMatches
import androidx.test.espresso.web.model.Atoms.scriptWithArgs
import androidx.test.espresso.web.sugar.Web.onWebView
import androidx.test.espresso.web.webdriver.DriverAtoms.findElement
import androidx.test.espresso.web.webdriver.DriverAtoms.getText
import androidx.test.espresso.web.webdriver.DriverAtoms.webClick
import androidx.test.espresso.web.webdriver.Locator
import com.wdiodemoapp.testshared.NavigationScreen
import com.wdiodemoapp.testshared.TestConfig
import com.wdiodemoapp.testshared.Waiters
import com.wdiodemoapp.testshared.WebViewScreen
import org.hamcrest.Matcher
import org.hamcrest.Matchers.containsString

/**
 * Instantiable Espresso-Web implementation of [WebViewScreen].
 *
 * Every DOM operation is scoped to [webViewMatcher], so a screen with multiple
 * WebViews can address a specific one. Site-specific actions live in
 * `EspressoDocSearchRobot`, not here.
 */
open class EspressoWebViewRobot(
    private val navigation: NavigationScreen = NavigationRobot,
    private val webViewMatcher: Matcher<View> = isAssignableFrom(WebView::class.java),
) : WebViewScreen {

    override fun open(): EspressoWebViewRobot = apply {
        navigation.openWebView()
        assertVisible()
    }

    override fun assertVisible(): EspressoWebViewRobot = apply {
        onView(webViewMatcher).check(matches(isDisplayed()))
    }

    fun assertWebViewDisplayed(): EspressoWebViewRobot = assertVisible()

    fun hasElement(cssSelector: String): Boolean =
        runCatching {
            onWebView(webViewMatcher)
                .withElement(findElement(Locator.CSS_SELECTOR, cssSelector))
        }.isSuccess

    fun typeInto(cssSelector: String, text: String): EspressoWebViewRobot = apply {
        waitForCssElement(cssSelector)
        onWebView(webViewMatcher)
            .withElement(findElement(Locator.CSS_SELECTOR, cssSelector))
            .perform(
                scriptWithArgs(
                    """
                    var el = arguments[0];
                    var text = arguments[1];
                    el.focus();
                    var descriptor = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value');
                    if (descriptor && descriptor.set) {
                        descriptor.set.call(el, text);
                    } else {
                        el.value = text;
                    }
                    el.dispatchEvent(new Event('input', { bubbles: true }));
                    el.dispatchEvent(new Event('change', { bubbles: true }));
                    """.trimIndent(),
                    listOf(text),
                ),
            )
    }

    fun clickCss(cssSelector: String, timeoutMs: Long = TestConfig.uiTimeoutMs * 2): EspressoWebViewRobot = apply {
        waitForCssElement(cssSelector, timeoutMs = timeoutMs)
        onWebView(webViewMatcher)
            .withElement(findElement(Locator.CSS_SELECTOR, cssSelector))
            .perform(webClick())
    }

    fun assertHeadingContains(
        cssSelector: String,
        expected: String,
        timeoutMs: Long = TestConfig.uiTimeoutMs * 2,
    ): EspressoWebViewRobot = apply {
        Waiters.waitUntilNoThrow(
            timeoutMs = timeoutMs,
            failureMessage = {
                "Timed out after ${timeoutMs}ms waiting for '$cssSelector' to contain '$expected'"
            },
        ) {
            onWebView(webViewMatcher)
                .withElement(findElement(Locator.CSS_SELECTOR, cssSelector))
                .check(webMatches(getText(), containsString(expected)))
        }
    }

    fun waitForCssElement(
        cssSelector: String,
        timeoutMs: Long = TestConfig.uiTimeoutMs,
    ): EspressoWebViewRobot = apply {
        Waiters.waitUntilNoThrow(
            timeoutMs = timeoutMs,
            failureMessage = {
                "Timed out after ${timeoutMs}ms waiting for CSS element '$cssSelector'"
            },
        ) {
            onWebView(webViewMatcher)
                .withElement(findElement(Locator.CSS_SELECTOR, cssSelector))
        }
    }
}

/**
 * Default singleton entry point delegating to [EspressoWebViewRobot].
 */
object WebViewRobot : EspressoWebViewRobot()
