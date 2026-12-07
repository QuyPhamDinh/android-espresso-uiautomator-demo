package com.wdiodemoapp.framework.screens

import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.assertion.ViewAssertions.doesNotExist
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import com.wdiodemoapp.testshared.AlertScreen
import org.hamcrest.Matchers.allOf
import org.hamcrest.Matchers.containsString

/**
 * Instantiable Espresso implementation of [AlertScreen] for native Android AlertDialog windows.
 */
open class EspressoAlertRobot : AlertScreen {

    override fun assertTitleOrMessageContains(expected: String): EspressoAlertRobot = apply {
        onView(withText(containsString(expected)))
            .inRoot(isDialog())
            .check(matches(isDisplayed()))
    }

    override fun assertMessageContains(expected: String): EspressoAlertRobot = apply {
        onView(allOf(withId(android.R.id.message), withText(containsString(expected))))
            .inRoot(isDialog())
            .check(matches(isDisplayed()))
    }

    override fun tapButton(buttonText: String): EspressoAlertRobot = apply {
        onView(withText(buttonText))
            .inRoot(isDialog())
            .perform(click())
    }

    override fun assertNoDialogWithText(text: String): EspressoAlertRobot = apply {
        onView(withText(containsString(text))).check(doesNotExist())
    }
}

/**
 * Default singleton entry point delegating to [EspressoAlertRobot].
 */
object AlertRobot : EspressoAlertRobot()
