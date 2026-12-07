package com.wdiodemoapp.tests.webview

import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.wdiodemoapp.MainActivity
import com.wdiodemoapp.framework.core.LocalWebServerRule
import com.wdiodemoapp.framework.rules.AppHybridTestRule
import com.wdiodemoapp.framework.screens.DocSearchRobot
import com.wdiodemoapp.framework.screens.SwipeRobot
import com.wdiodemoapp.framework.screens.WebViewRobot
import com.wdiodemoapp.testshared.Flaky
import com.wdiodemoapp.testshared.RegressionTest
import com.wdiodemoapp.testshared.WebViewTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

@WebViewTest
@RegressionTest
@Flaky(retries = 1, reason = "WebView page-load timing on cold emulators")
@RunWith(AndroidJUnit4::class)
class WebViewTests {

    private val webServer = LocalWebServerRule()

    @get:Rule
    val rules: RuleChain = RuleChain
        .outerRule(webServer)
        .around(
            AppHybridTestRule(
                intentProvider = {
                    Intent(
                        ApplicationProvider.getApplicationContext(),
                        MainActivity::class.java,
                    ).putExtra(MainActivity.EXTRA_WEBVIEW_URL, webServer.baseUrl)
                },
            ),
        )

    @Test
    fun webViewSearchOpensUrlDocumentation() {
        WebViewRobot.open()
        DocSearchRobot.openSearch()
            .typeQuery("url")
            .openHit(0)
            .assertDocumentHeading("url")
    }

    @Test
    fun switchesCleanlyBetweenWebViewNativeAndWebView() {
        WebViewRobot.open()
        DocSearchRobot.openSearch()

        SwipeRobot.open()

        WebViewRobot.open()
        DocSearchRobot.typeQuery("OCR Testing")
            .openDocument("/docs/ocr-testing/ocr-testing")
            .assertDocumentHeading("OCR Testing")
    }
}
