package com.wdiodemoapp.testshared

/**
 * Driver-agnostic navigation screen contract shared by Espresso and UIAutomator Robots.
 */
interface NavigationScreen {
    fun openHome(): NavigationScreen
    fun openWebView(): NavigationScreen
    fun openLogin(): NavigationScreen
    fun openForms(): NavigationScreen
    fun openSwipe(): NavigationScreen
    fun openDrag(): NavigationScreen
    fun openTab(tabContentDesc: String): NavigationScreen
    fun assertTabBarReady(): NavigationScreen
    fun assertTabSelected(tabContentDesc: String): NavigationScreen
}

/**
 * Driver-agnostic Home screen contract shared by Espresso and UIAutomator Robots.
 */
interface HomeScreen {
    fun open(): HomeScreen
    fun assertVisible(): HomeScreen
    fun assertReadableText(vararg textSnippets: String): HomeScreen
}

/**
 * Driver-agnostic Login / Sign Up screen contract shared by Espresso and UIAutomator Robots.
 */
interface LoginScreen {
    fun open(): LoginScreen
    fun assertVisible(): LoginScreen
    fun switchToLogin(): LoginScreen
    fun switchToSignUp(): LoginScreen
    fun assertRepeatPasswordVisible(visible: Boolean): LoginScreen
    fun dismissKeyboardViaHeader(): LoginScreen
    fun login(email: String, password: String): LoginScreen
    fun signUp(email: String, password: String, repeatPassword: String = password): LoginScreen
}

/**
 * Driver-agnostic Forms screen contract shared by Espresso and UIAutomator Robots.
 */
interface FormsScreen {
    fun open(): FormsScreen
    fun assertVisible(): FormsScreen
    fun enterText(text: String): FormsScreen
    fun assertInputText(expected: String): FormsScreen
    fun assertInputEmpty(previousDraft: String? = null): FormsScreen
    fun setSwitch(on: Boolean): FormsScreen
    fun assertSwitchChecked(expected: Boolean): FormsScreen
    fun assertStateCleared(previousDraft: String? = null): FormsScreen
}

/**
 * Driver-agnostic Swipe carousel screen contract shared by Espresso and UIAutomator Robots.
 */
interface SwipeScreen {
    fun open(): SwipeScreen
    fun assertVisible(): SwipeScreen
    fun assertCardDisplayed(index: Int): SwipeScreen
    fun swipeLeft(): SwipeScreen
    fun swipeRight(): SwipeScreen
    fun scrollToSurpriseLogo(): SwipeScreen
}

/**
 * Driver-agnostic Drag-and-Drop screen contract shared by Espresso and UIAutomator Robots.
 */
interface DragScreen {
    fun open(): DragScreen
    fun assertVisible(): DragScreen
    fun solvePuzzle(): DragScreen
    fun assertRetryVisible(): DragScreen
    fun tapRetry(): DragScreen
    fun assertRenewVisible(): DragScreen
    fun tapRenew(): DragScreen
}

/**
 * Driver-agnostic WebView screen contract shared by Espresso and UIAutomator Robots.
 *
 * DOM-level helpers stay on the Espresso implementation because the black-box
 * UIAutomator driver can only assert the native WebView surface.
 */
interface WebViewScreen {
    fun open(): WebViewScreen
    fun assertVisible(): WebViewScreen
}

/**
 * Driver-agnostic native alert dialog contract shared by Espresso and UIAutomator Robots.
 */
interface AlertScreen {
    fun assertTitleOrMessageContains(expected: String): AlertScreen
    fun assertMessageContains(expected: String): AlertScreen
    fun tapButton(buttonText: String): AlertScreen
    fun assertNoDialogWithText(text: String): AlertScreen
}
