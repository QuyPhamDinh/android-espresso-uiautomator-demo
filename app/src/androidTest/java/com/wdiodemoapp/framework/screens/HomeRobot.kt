package com.wdiodemoapp.framework.screens

import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.isRoot
import androidx.test.espresso.matcher.ViewMatchers.withText
import com.wdiodemoapp.framework.core.CustomMatchers.clickableControlsHaveAccessibleNames
import com.wdiodemoapp.framework.core.EspressoActions.assertDisplayed
import com.wdiodemoapp.testshared.HomeScreen
import com.wdiodemoapp.testshared.NavigationScreen
import com.wdiodemoapp.uiidentifiers.AccessibilityIds
import org.hamcrest.Matchers.containsString

/**
 * Instantiable Espresso implementation of [HomeScreen] for Home assertions
 * and accessibility inspections.
 */
open class EspressoHomeRobot(
    private val navigation: NavigationScreen = NavigationRobot,
) : HomeScreen {

    override fun open(): EspressoHomeRobot = apply {
        navigation.openHome()
        assertVisible()
    }

    override fun assertVisible(): EspressoHomeRobot = apply {
        assertDisplayed(AccessibilityIds.Screens.HOME)
    }

    override fun assertReadableText(vararg textSnippets: String): EspressoHomeRobot = apply {
        assertVisible()
        textSnippets.forEach { snippet ->
            onView(withText(containsString(snippet))).check(matches(isDisplayed()))
        }
    }

    fun assertAllClickableControlsNamed(): EspressoHomeRobot = apply {
        assertVisible()
        onView(isRoot()).check(clickableControlsHaveAccessibleNames())
    }
}

/**
 * Default singleton entry point delegating to [EspressoHomeRobot].
 */
object HomeRobot : EspressoHomeRobot()
