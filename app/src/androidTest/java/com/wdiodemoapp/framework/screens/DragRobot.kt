package com.wdiodemoapp.framework.screens

import com.wdiodemoapp.framework.core.EspressoActions.assertDisplayed
import com.wdiodemoapp.framework.core.EspressoActions.tapDesc
import com.wdiodemoapp.framework.core.GestureActions
import com.wdiodemoapp.testshared.DragScreen
import com.wdiodemoapp.testshared.NavigationScreen
import com.wdiodemoapp.uiidentifiers.AccessibilityIds

/**
 * Instantiable Espresso implementation of [DragScreen] for the 3x3 Drag-and-Drop puzzle.
 */
open class EspressoDragRobot(
    private val navigation: NavigationScreen = NavigationRobot,
    private val gestures: GestureActions = GestureActions.create(),
) : DragScreen {

    override fun open(): EspressoDragRobot = apply {
        navigation.openDrag()
        assertVisible()
    }

    override fun assertVisible(): EspressoDragRobot = apply {
        assertDisplayed(AccessibilityIds.Screens.DRAG)
    }

    override fun solvePuzzle(): EspressoDragRobot = apply {
        AccessibilityIds.Drag.PUZZLE_PAIRS.forEach { (sourceDesc, targetDesc) ->
            gestures.dragAndDrop(sourceDesc, targetDesc)
        }
    }

    override fun assertRetryVisible(): EspressoDragRobot = apply {
        assertDisplayed(AccessibilityIds.Drag.RETRY)
    }

    override fun tapRetry(): EspressoDragRobot = apply {
        tapDesc(AccessibilityIds.Drag.RETRY)
    }

    override fun assertRenewVisible(): EspressoDragRobot = apply {
        assertDisplayed(AccessibilityIds.Drag.RENEW)
    }

    override fun tapRenew(): EspressoDragRobot = apply {
        tapDesc(AccessibilityIds.Drag.RENEW)
    }
}

/**
 * Default singleton entry point delegating to [EspressoDragRobot].
 */
object DragRobot : EspressoDragRobot()
