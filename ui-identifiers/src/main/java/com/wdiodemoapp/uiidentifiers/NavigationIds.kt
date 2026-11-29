package com.wdiodemoapp.uiidentifiers

/** Bottom navigation tab identifiers and top-level screen identifiers. */
object TabIds {
    const val HOME = "Home"
    const val WEBVIEW = "Webview"
    const val LOGIN = "Login"
    const val FORMS = "Forms"
    const val SWIPE = "Swipe"
    const val DRAG = "Drag"
    val ALL = listOf(HOME, WEBVIEW, LOGIN, FORMS, SWIPE, DRAG)
}

object ScreenIds {
    const val HOME = "Home-screen"
    const val LOGIN = "Login-screen"
    const val FORMS = "Forms-screen"
    const val SWIPE = "Swipe-screen"
    const val DRAG = "Drag-drop-screen"
}

object DeepLinkRoutes {
    const val SCHEME = "wdio"
    const val SCHEME_URI = "$SCHEME://"
    const val HOME = "home"
    const val WEBVIEW = "webview"
    const val LOGIN = "login"
    const val FORMS = "forms"
    const val SWIPE = "swipe"
    const val DRAG = "drag"
}
