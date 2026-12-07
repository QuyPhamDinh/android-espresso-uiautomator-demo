package com.wdiodemoapp.framework.screens

/**
 * Site-specific robot for the WebdriverIO DocSearch fixture served by
 * `LocalWebServerRule`. Generic WebView primitives stay in [EspressoWebViewRobot].
 */
open class EspressoDocSearchRobot(
    private val webView: EspressoWebViewRobot = WebViewRobot,
) {

    fun open(): EspressoDocSearchRobot = apply {
        webView.open()
        openSearch()
    }

    fun openSearch(): EspressoDocSearchRobot = apply {
        webView.waitForCssElement(".DocSearch")
        webView.clickCss(".DocSearch")
        webView.waitForCssElement(".DocSearch-Input")
    }

    fun ensureSearchOpen(): EspressoDocSearchRobot = apply {
        if (!webView.hasElement(".DocSearch-Input")) {
            openSearch()
        }
    }

    fun typeQuery(query: String): EspressoDocSearchRobot = apply {
        ensureSearchOpen()
        webView.waitForCssElement(".DocSearch-Input")
        webView.typeInto(".DocSearch-Input", query)
    }

    fun openHit(index: Int): EspressoDocSearchRobot = apply {
        webView.clickCss("#docsearch-hits0-item-$index a")
    }

    fun openDocument(documentPath: String): EspressoDocSearchRobot = apply {
        webView.clickCss(".DocSearch-Hit a[href*=\"$documentPath\"]")
    }

    fun assertDocumentHeading(title: String): EspressoDocSearchRobot = apply {
        webView.assertHeadingContains("header h1", title)
    }
}

/**
 * Default singleton entry point delegating to [EspressoDocSearchRobot].
 */
object DocSearchRobot : EspressoDocSearchRobot()
