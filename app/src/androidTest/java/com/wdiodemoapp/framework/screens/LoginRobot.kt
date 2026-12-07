package com.wdiodemoapp.framework.screens

import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withText
import com.wdiodemoapp.framework.core.EspressoActions.assertDisplayed
import com.wdiodemoapp.framework.core.EspressoActions.onDesc
import com.wdiodemoapp.framework.core.EspressoActions.replaceTextAndCloseKeyboard
import com.wdiodemoapp.framework.core.EspressoActions.tapDesc
import com.wdiodemoapp.testshared.LoginScreen
import com.wdiodemoapp.testshared.NavigationScreen
import com.wdiodemoapp.uiidentifiers.AccessibilityIds
import com.wdiodemoapp.uiresources.R as UiR
import org.hamcrest.Matchers.not

/**
 * Instantiable Espresso implementation of [LoginScreen] for Login / Sign Up form interactions.
 */
open class EspressoLoginRobot(
    private val navigation: NavigationScreen = NavigationRobot,
) : LoginScreen {

    override fun open(): EspressoLoginRobot = apply {
        navigation.openLogin()
        assertVisible()
    }

    override fun assertVisible(): EspressoLoginRobot = apply {
        assertDisplayed(AccessibilityIds.Screens.LOGIN)
    }

    override fun switchToLogin(): EspressoLoginRobot = apply {
        tapDesc(AccessibilityIds.Login.LOGIN_TAB)
        assertRepeatPasswordVisible(false)
    }

    override fun switchToSignUp(): EspressoLoginRobot = apply {
        tapDesc(AccessibilityIds.Login.SIGNUP_TAB)
        assertRepeatPasswordVisible(true)
    }

    override fun assertRepeatPasswordVisible(visible: Boolean): EspressoLoginRobot = apply {
        onDesc(AccessibilityIds.Login.REPEAT_PASSWORD)
            .check(matches(if (visible) isDisplayed() else not(isDisplayed())))
    }

    override fun dismissKeyboardViaHeader(): EspressoLoginRobot = apply {
        onView(withText(UiR.string.login_header)).perform(click())
    }

    override fun login(email: String, password: String): EspressoLoginRobot = apply {
        switchToLogin()
        replaceTextAndCloseKeyboard(AccessibilityIds.Login.EMAIL, email)
        replaceTextAndCloseKeyboard(AccessibilityIds.Login.PASSWORD, password)
        tapDesc(AccessibilityIds.Login.LOGIN_BUTTON)
    }

    override fun signUp(
        email: String,
        password: String,
        repeatPassword: String,
    ): EspressoLoginRobot = apply {
        switchToSignUp()
        replaceTextAndCloseKeyboard(AccessibilityIds.Login.EMAIL, email)
        replaceTextAndCloseKeyboard(AccessibilityIds.Login.PASSWORD, password)
        replaceTextAndCloseKeyboard(AccessibilityIds.Login.REPEAT_PASSWORD, repeatPassword)
        tapDesc(AccessibilityIds.Login.SIGNUP_BUTTON)
    }
}

/**
 * Default singleton entry point delegating to [EspressoLoginRobot].
 */
object LoginRobot : EspressoLoginRobot()
