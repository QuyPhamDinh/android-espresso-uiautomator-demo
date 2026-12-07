package com.wdiodemoapp

import androidx.test.espresso.IdlingResource
import androidx.test.espresso.idling.CountingIdlingResource

/**
 * Lightweight Espresso IdlingResource hooks so tests synchronize deterministically
 * with tab fragment transitions, WebView page loads, and ViewPager2 carousel settle animations.
 */
object IdlingHooks {
    private class ToggleHook(name: String) {
        val resource = CountingIdlingResource(name)
        private var busy = false

        fun setBusy(active: Boolean) {
            if (active && !busy) {
                busy = true
                resource.increment()
            } else if (!active && busy) {
                busy = false
                resource.decrement()
            }
        }
    }

    private val navigationHook = ToggleHook("TabNavigation")
    private val webViewHook = ToggleHook("WebViewPageLoad")
    private val carouselHook = ToggleHook("CarouselScroll")

    val navigationResource: CountingIdlingResource get() = navigationHook.resource
    val webViewResource: CountingIdlingResource get() = webViewHook.resource
    val carouselResource: CountingIdlingResource get() = carouselHook.resource

    /** Every hook the app currently exposes, used as the default test registration set. */
    val allResources: List<IdlingResource>
        get() = listOf(navigationResource, webViewResource, carouselResource)

    fun onTabTransition(transitioning: Boolean) = navigationHook.setBusy(transitioning)

    fun onWebViewLoading(loading: Boolean) = webViewHook.setBusy(loading)

    fun onCarouselScrolling(scrolling: Boolean) = carouselHook.setBusy(scrolling)
}
