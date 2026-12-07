package com.wdiodemoapp.testshared

import android.content.Context
import android.content.res.Resources
import android.webkit.WebView
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import com.wdiodemoapp.uiidentifiers.AccessibilityIds
import com.wdiodemoapp.uiresources.R as UiR
import java.util.regex.Pattern
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue

/**
 * Out-of-process UIAutomator implementation of [NavigationScreen] for black-box test APKs.
 */
open class UiAutomatorNavigationRobot(
    private val device: UiDevice,
    private val packageName: String = TestConfig.packageName,
) : NavigationScreen {

    override fun openHome(): UiAutomatorNavigationRobot = openTab(AccessibilityIds.Tabs.HOME)
    override fun openWebView(): UiAutomatorNavigationRobot = openTab(AccessibilityIds.Tabs.WEBVIEW)
    override fun openLogin(): UiAutomatorNavigationRobot = openTab(AccessibilityIds.Tabs.LOGIN)
    override fun openForms(): UiAutomatorNavigationRobot = openTab(AccessibilityIds.Tabs.FORMS)
    override fun openSwipe(): UiAutomatorNavigationRobot = openTab(AccessibilityIds.Tabs.SWIPE)
    override fun openDrag(): UiAutomatorNavigationRobot = openTab(AccessibilityIds.Tabs.DRAG)

    override fun openTab(tabContentDesc: String): UiAutomatorNavigationRobot = apply {
        waitFor(device, packageName, tabContentDesc).click()
    }

    override fun assertTabBarReady(): UiAutomatorNavigationRobot = apply {
        waitFor(device, packageName, AccessibilityIds.Tabs.HOME)
    }

    override fun assertTabSelected(tabContentDesc: String): UiAutomatorNavigationRobot = apply {
        assertTrue(
            "Expected tab '$tabContentDesc' to be selected",
            device.wait(
                Until.findObject(descSelector(packageName, tabContentDesc).selected(true)),
                TestConfig.uiTimeoutMs,
            ) != null,
        )
    }
}

/**
 * Out-of-process UIAutomator implementation of [HomeScreen] for black-box test APKs.
 */
open class UiAutomatorHomeRobot(
    private val device: UiDevice,
    private val navigation: NavigationScreen = UiAutomatorNavigationRobot(device),
    private val packageName: String = TestConfig.packageName,
) : HomeScreen {

    override fun open(): UiAutomatorHomeRobot = apply {
        navigation.openHome()
        assertVisible()
    }

    override fun assertVisible(): UiAutomatorHomeRobot = apply {
        waitFor(device, packageName, AccessibilityIds.Screens.HOME)
    }

    override fun assertReadableText(vararg textSnippets: String): UiAutomatorHomeRobot = apply {
        assertVisible()
        textSnippets.forEach { snippet ->
            assertTrue(
                "Expected text '$snippet' on the Home screen",
                device.wait(
                    Until.findObject(By.textContains(snippet).pkg(packageName)),
                    TestConfig.uiTimeoutMs,
                ) != null,
            )
        }
    }
}

/**
 * Out-of-process UIAutomator implementation of [LoginScreen] for black-box test APKs.
 */
open class UiAutomatorLoginRobot(
    private val device: UiDevice,
    private val navigation: NavigationScreen = UiAutomatorNavigationRobot(device),
    private val packageName: String = TestConfig.packageName,
    private val context: Context = InstrumentationRegistry.getInstrumentation().context,
) : LoginScreen {

    override fun open(): UiAutomatorLoginRobot = apply {
        navigation.openLogin()
        assertVisible()
    }

    override fun assertVisible(): UiAutomatorLoginRobot = apply {
        waitFor(device, packageName, AccessibilityIds.Screens.LOGIN)
    }

    override fun switchToLogin(): UiAutomatorLoginRobot = apply {
        waitFor(device, packageName, AccessibilityIds.Login.LOGIN_TAB).click()
        assertRepeatPasswordVisible(false)
    }

    override fun switchToSignUp(): UiAutomatorLoginRobot = apply {
        waitFor(device, packageName, AccessibilityIds.Login.SIGNUP_TAB).click()
        assertRepeatPasswordVisible(true)
    }

    override fun assertRepeatPasswordVisible(visible: Boolean): UiAutomatorLoginRobot = apply {
        val selector = descSelector(packageName, AccessibilityIds.Login.REPEAT_PASSWORD)
        val appeared = if (visible) {
            device.wait(Until.findObject(selector), TestConfig.uiTimeoutMs) != null
        } else {
            device.wait(Until.gone(selector), TestConfig.uiTimeoutMs)
        }
        assertTrue(
            "Expected repeat-password field visible=$visible",
            appeared,
        )
    }

    override fun dismissKeyboardViaHeader(): UiAutomatorLoginRobot = apply {
        waitForText(device, packageName, resolveString(context, UiR.string.login_header)).click()
        device.waitForIdle()
    }

    override fun login(email: String, password: String): UiAutomatorLoginRobot = apply {
        switchToLogin()
        setField(AccessibilityIds.Login.EMAIL, email)
        setField(AccessibilityIds.Login.PASSWORD, password)
        dismissKeyboardViaHeader()
        waitFor(device, packageName, AccessibilityIds.Login.LOGIN_BUTTON).click()
    }

    override fun signUp(
        email: String,
        password: String,
        repeatPassword: String,
    ): UiAutomatorLoginRobot = apply {
        switchToSignUp()
        setField(AccessibilityIds.Login.EMAIL, email)
        setField(AccessibilityIds.Login.PASSWORD, password)
        setField(AccessibilityIds.Login.REPEAT_PASSWORD, repeatPassword)
        dismissKeyboardViaHeader()
        waitFor(device, packageName, AccessibilityIds.Login.SIGNUP_BUTTON).click()
    }

    private fun setField(contentDescription: String, value: String) {
        val field = waitFor(device, packageName, contentDescription)
        field.click()
        field.text = value
    }
}

/**
 * Out-of-process UIAutomator implementation of [FormsScreen] for black-box test APKs.
 */
open class UiAutomatorFormsRobot(
    private val device: UiDevice,
    private val navigation: NavigationScreen = UiAutomatorNavigationRobot(device),
    private val packageName: String = TestConfig.packageName,
    private val context: Context = InstrumentationRegistry.getInstrumentation().context,
) : FormsScreen {

    override fun open(): UiAutomatorFormsRobot = apply {
        navigation.openForms()
        assertVisible()
    }

    override fun assertVisible(): UiAutomatorFormsRobot = apply {
        waitFor(device, packageName, AccessibilityIds.Screens.FORMS)
    }

    override fun enterText(text: String): UiAutomatorFormsRobot = apply {
        val input = waitFor(device, packageName, AccessibilityIds.Forms.TEXT_INPUT)
        input.text = text
    }

    override fun assertInputText(expected: String): UiAutomatorFormsRobot = apply {
        val actual = waitFor(device, packageName, AccessibilityIds.Forms.TEXT_INPUT).text.orEmpty()
        assertEquals("Unexpected Forms input text", expected, actual)
    }

    override fun assertInputEmpty(previousDraft: String?): UiAutomatorFormsRobot = apply {
        val inputText = waitFor(device, packageName, AccessibilityIds.Forms.TEXT_INPUT).text.orEmpty()
        if (previousDraft != null) {
            assertNotEquals("Expected temporary draft '$previousDraft' to be cleared", previousDraft, inputText)
        }
        val localizedHint = resolveString(context, UiR.string.forms_input_hint)
        // UIAutomator exposes an empty EditText's localized hint string as its text property.
        assertTrue(
            "Expected cleared/hint text ('$localizedHint') in Forms input, found '$inputText'",
            inputText.isEmpty() || inputText == localizedHint,
        )
    }

    override fun setSwitch(on: Boolean): UiAutomatorFormsRobot = apply {
        val switchToggle = waitFor(device, packageName, AccessibilityIds.Forms.SWITCH)
        if (switchToggle.isChecked != on) {
            switchToggle.click()
        }
        assertSwitchChecked(on)
    }

    override fun assertSwitchChecked(expected: Boolean): UiAutomatorFormsRobot = apply {
        assertTrue(
            "Expected Forms switch checked=$expected",
            device.wait(
                Until.findObject(descSelector(packageName, AccessibilityIds.Forms.SWITCH).checked(expected)),
                TestConfig.uiTimeoutMs,
            ) != null,
        )
    }

    override fun assertStateCleared(previousDraft: String?): UiAutomatorFormsRobot = apply {
        assertInputEmpty(previousDraft)
        assertSwitchChecked(false)
    }
}

/**
 * Out-of-process UIAutomator implementation of [SwipeScreen] for black-box test APKs.
 */
open class UiAutomatorSwipeRobot(
    private val device: UiDevice,
    private val navigation: NavigationScreen = UiAutomatorNavigationRobot(device),
    private val packageName: String = TestConfig.packageName,
) : SwipeScreen {

    override fun open(): UiAutomatorSwipeRobot = apply {
        navigation.openSwipe()
        assertVisible()
    }

    override fun assertVisible(): UiAutomatorSwipeRobot = apply {
        waitFor(device, packageName, AccessibilityIds.Screens.SWIPE)
    }

    override fun assertCardDisplayed(index: Int): UiAutomatorSwipeRobot = apply {
        waitFor(device, packageName, AccessibilityIds.Swipe.CARDS[index])
    }

    override fun swipeLeft(): UiAutomatorSwipeRobot = apply {
        swipe(forward = true)
    }

    override fun swipeRight(): UiAutomatorSwipeRobot = apply {
        swipe(forward = false)
    }

    override fun scrollToSurpriseLogo(): UiAutomatorSwipeRobot = apply {
        val screen = waitFor(device, packageName, AccessibilityIds.Screens.SWIPE).visibleBounds
        Waiters.waitUntilNoThrow(
            timeoutMs = TestConfig.uiTimeoutMs,
            failureMessage = { "Timed out waiting for the surprise logo" },
        ) {
            if (device.findObject(descSelector(packageName, AccessibilityIds.Swipe.LOGO)) == null) {
                device.swipe(
                    screen.centerX(),
                    screen.top + (screen.height() * 0.8).toInt(),
                    screen.centerX(),
                    screen.top + (screen.height() * 0.2).toInt(),
                    20,
                )
                device.waitForIdle()
            }
            checkNotNull(device.findObject(descSelector(packageName, AccessibilityIds.Swipe.LOGO))) {
                "Surprise logo is not visible"
            }
        }
    }

    private fun swipe(forward: Boolean) {
        val bounds = waitFor(device, packageName, AccessibilityIds.Swipe.CAROUSEL).visibleBounds
        val startFraction = if (forward) 0.8 else 0.2
        val endFraction = if (forward) 0.2 else 0.8
        device.swipe(
            bounds.left + (bounds.width() * startFraction).toInt(),
            bounds.centerY(),
            bounds.left + (bounds.width() * endFraction).toInt(),
            bounds.centerY(),
            20,
        )
        device.waitForIdle()
    }
}

/**
 * Out-of-process UIAutomator implementation of [DragScreen] for black-box test APKs.
 */
open class UiAutomatorDragRobot(
    private val device: UiDevice,
    private val navigation: NavigationScreen = UiAutomatorNavigationRobot(device),
    private val packageName: String = TestConfig.packageName,
) : DragScreen {

    override fun open(): UiAutomatorDragRobot = apply {
        navigation.openDrag()
        assertVisible()
    }

    override fun assertVisible(): UiAutomatorDragRobot = apply {
        waitFor(device, packageName, AccessibilityIds.Screens.DRAG)
    }

    override fun solvePuzzle(): UiAutomatorDragRobot = apply {
        AccessibilityIds.Drag.PUZZLE_PAIRS.forEach { (sourceDesc, targetDesc) ->
            dragBetween(sourceDesc, targetDesc)
        }
    }

    override fun assertRetryVisible(): UiAutomatorDragRobot = apply {
        waitFor(device, packageName, AccessibilityIds.Drag.RETRY)
    }

    override fun tapRetry(): UiAutomatorDragRobot = apply {
        waitFor(device, packageName, AccessibilityIds.Drag.RETRY).click()
    }

    override fun assertRenewVisible(): UiAutomatorDragRobot = apply {
        waitFor(device, packageName, AccessibilityIds.Drag.RENEW)
    }

    override fun tapRenew(): UiAutomatorDragRobot = apply {
        waitFor(device, packageName, AccessibilityIds.Drag.RENEW).click()
    }

    private fun dragBetween(sourceContentDesc: String, targetContentDesc: String) {
        val source = waitFor(device, packageName, sourceContentDesc).visibleBounds
        val target = waitFor(device, packageName, targetContentDesc).visibleBounds
        device.drag(source.centerX(), source.centerY(), target.centerX(), target.centerY(), 24)
        device.waitForIdle()
    }
}

/**
 * Out-of-process UIAutomator implementation of [WebViewScreen] for black-box test APKs.
 *
 * Only native WebView visibility is asserted; DOM interactions belong to the
 * Espresso-Web implementation.
 */
open class UiAutomatorWebViewRobot(
    private val device: UiDevice,
    private val navigation: NavigationScreen = UiAutomatorNavigationRobot(device),
    private val packageName: String = TestConfig.packageName,
) : WebViewScreen {

    override fun open(): UiAutomatorWebViewRobot = apply {
        navigation.openWebView()
        assertVisible()
    }

    override fun assertVisible(): UiAutomatorWebViewRobot = apply {
        assertTrue(
            "WebView did not appear in $packageName",
            device.wait(
                Until.hasObject(By.clazz(WebView::class.java).pkg(packageName)),
                TestConfig.uiTimeoutMs,
            ),
        )
    }
}

/**
 * Out-of-process UIAutomator implementation of [AlertScreen] for black-box test APKs.
 */
open class UiAutomatorAlertRobot(
    private val device: UiDevice,
    private val packageName: String = TestConfig.packageName,
) : AlertScreen {

    override fun assertTitleOrMessageContains(expected: String): UiAutomatorAlertRobot = apply {
        assertTrue(
            "Expected dialog title or message to contain '$expected'",
            device.wait(
                Until.findObject(By.textContains(expected).pkg(packageName)),
                TestConfig.dialogTimeoutMs,
            ) != null,
        )
    }

    override fun assertMessageContains(expected: String): UiAutomatorAlertRobot = apply {
        assertTrue(
            "Expected dialog message to contain '$expected'",
            device.wait(
                Until.findObject(By.res("android", "message").textContains(expected).pkg(packageName)),
                TestConfig.dialogTimeoutMs,
            ) != null,
        )
    }

    override fun tapButton(buttonText: String): UiAutomatorAlertRobot = apply {
        // AlertDialog buttons use isAllCaps = true, so UIAutomator exposes
        // "CANCEL"/"ASK ME LATER" even though the string resource is mixed case.
        val selector = By.text(Pattern.compile(Pattern.quote(buttonText), Pattern.CASE_INSENSITIVE))
            .pkg(packageName)
        checkNotNull(
            device.wait(Until.findObject(selector), TestConfig.dialogTimeoutMs),
        ) { "Dialog button '$buttonText' did not appear" }.click()
    }

    override fun assertNoDialogWithText(text: String): UiAutomatorAlertRobot = apply {
        assertTrue(
            "Dialog with text '$text' is still visible",
            device.wait(
                Until.gone(By.textContains(text).pkg(packageName)),
                TestConfig.dialogTimeoutMs,
            ),
        )
    }
}

private fun waitFor(device: UiDevice, packageName: String, contentDesc: String): UiObject2 =
    checkNotNull(device.wait(Until.findObject(descSelector(packageName, contentDesc)), TestConfig.uiTimeoutMs)) {
        "Element with content-desc='$contentDesc' did not appear in $packageName"
    }

/**
 * Resolves a string from the instrumentation/test APK first, then falls back to
 * the target app. `:lifecycle-androidTest` packages `:ui-resources` into the
 * test APK (`instrumentation.context`), while `:app` tests normally resolve
 * through `instrumentation.targetContext`.
 */
private fun resolveString(context: Context, resId: Int): String =
    try {
        context.getString(resId)
    } catch (_: Resources.NotFoundException) {
        InstrumentationRegistry.getInstrumentation().targetContext.getString(resId)
    }

private fun waitForText(device: UiDevice, packageName: String, text: String): UiObject2 =
    checkNotNull(device.wait(Until.findObject(By.text(text).pkg(packageName)), TestConfig.uiTimeoutMs)) {
        "Element with text='$text' did not appear in $packageName"
    }

private fun descSelector(packageName: String, contentDesc: String): BySelector =
    By.desc(contentDesc).pkg(packageName)
