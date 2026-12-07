package com.wdiodemoapp.framework.core

import android.view.View
import android.widget.ScrollView
import androidx.core.widget.NestedScrollView
import androidx.recyclerview.widget.RecyclerView
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.PerformException
import androidx.test.espresso.UiController
import androidx.test.espresso.ViewAction
import androidx.test.espresso.ViewInteraction
import androidx.test.espresso.action.ViewActions.clearText
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.closeSoftKeyboard
import androidx.test.espresso.action.ViewActions.replaceText
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.contrib.RecyclerViewActions
import androidx.test.espresso.matcher.ViewMatchers.hasDescendant
import androidx.test.espresso.matcher.ViewMatchers.isAssignableFrom
import androidx.test.espresso.matcher.ViewMatchers.isDescendantOfA
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.isDisplayingAtLeast
import androidx.test.espresso.matcher.ViewMatchers.withContentDescription
import org.hamcrest.Matcher
import org.hamcrest.Matchers.allOf
import org.hamcrest.Matchers.anyOf

/**
 * Shared Espresso interaction helpers handling scrollable containers
 * (`ScrollView`, `NestedScrollView`, `RecyclerView`) and soft keyboard dismissal.
 *
 * Every action takes a [Matcher] so callers can use content descriptions,
 * resource ids, text, or custom matchers interchangeably.
 */
object EspressoActions {

    fun onDesc(contentDescription: String): ViewInteraction =
        onView(withContentDescription(contentDescription))

    fun tapDesc(contentDescription: String) {
        scrollIfNeededAndTap(withContentDescription(contentDescription))
    }

    fun scrollIfNeededAndTap(matcher: Matcher<View>) {
        val view = onView(matcher)
        ensureVisible(view, matcher)
        view.perform(click())
    }

    fun ensureVisible(matcher: Matcher<View>): ViewInteraction {
        val view = onView(matcher)
        ensureVisible(view, matcher)
        return view
    }

    fun replaceTextAndCloseKeyboard(contentDescription: String, text: String) {
        replaceTextAndCloseKeyboard(withContentDescription(contentDescription), text)
    }

    fun replaceTextAndCloseKeyboard(matcher: Matcher<View>, text: String) {
        val target = onView(matcher)
        ensureVisible(target, matcher)
        if (text.isEmpty()) {
            target.perform(clearText(), closeSoftKeyboard())
        } else {
            target.perform(replaceText(text), closeSoftKeyboard())
        }
    }

    fun assertDisplayed(contentDescription: String) {
        assertDisplayed(withContentDescription(contentDescription))
    }

    fun assertDisplayed(matcher: Matcher<View>) {
        onView(matcher).check(matches(isDisplayed()))
    }

    private fun ensureVisible(view: ViewInteraction, matcher: Matcher<View>) {
        if (isDisplayingAtLeast90(view)) return

        if (runCatching { view.perform(scrollToIfInScrollable()) }.isSuccess && isDisplayingAtLeast90(view)) {
            return
        }

        if (runCatching {
                val rowMatcher = anyOf(matcher, hasDescendant(matcher))
                onView(
                    allOf(
                        isAssignableFrom(RecyclerView::class.java),
                        isDisplayed(),
                    ),
                ).perform(RecyclerViewActions.scrollTo<RecyclerView.ViewHolder>(rowMatcher))
            }.isSuccess && isDisplayingAtLeast90(view)) {
            return
        }
    }

    private fun isDisplayingAtLeast90(view: ViewInteraction): Boolean =
        runCatching { view.check(matches(isDisplayingAtLeast(90))) }.isSuccess

    private fun scrollToIfInScrollable(): ViewAction = object : ViewAction {
        override fun getConstraints(): Matcher<View> =
            isDescendantOfA(
                anyOf(
                    isAssignableFrom(ScrollView::class.java),
                    isAssignableFrom(NestedScrollView::class.java),
                ),
            )

        override fun getDescription(): String = "scroll to view inside ScrollView"

        override fun perform(uiController: UiController, view: View) {
            try {
                scrollTo().perform(uiController, view)
            } catch (error: PerformException) {
                throw error
            }
        }
    }
}
