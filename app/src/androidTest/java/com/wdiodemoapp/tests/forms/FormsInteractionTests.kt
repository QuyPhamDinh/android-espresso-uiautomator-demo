package com.wdiodemoapp.tests.forms

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.wdiodemoapp.framework.rules.AppHybridTestRule
import com.wdiodemoapp.framework.screens.AlertRobot
import com.wdiodemoapp.framework.screens.FormsRobot
import com.wdiodemoapp.testshared.FormsTest
import com.wdiodemoapp.testshared.RegressionTest
import com.wdiodemoapp.testshared.SmokeTest
import com.wdiodemoapp.uiidentifiers.AccessibilityIds
import com.wdiodemoapp.uiresources.R as UiR
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@FormsTest
@RunWith(AndroidJUnit4::class)
class FormsInteractionTests {

    @get:Rule
    val app = AppHybridTestRule()

    private fun str(resId: Int): String =
        InstrumentationRegistry.getInstrumentation().targetContext.getString(resId)

    @SmokeTest
    @Test
    fun textInputMirrorsTypedText() {
        val sample = "Hello, this is a demo app"
        FormsRobot.open()
            .enterText(sample)
            .assertMirrorContains(sample)
    }

    @SmokeTest
    @Test
    fun switchTogglesOnAndOff() {
        FormsRobot.open()
            .assertSwitchChecked(false)
            .setSwitch(true)
            .assertSwitchChecked(true)
            .setSwitch(false)
            .assertSwitchChecked(false)
    }

    @RegressionTest
    @Test
    fun dropdownSelectsAllThreeOptions() {
        FormsRobot.open()
        AccessibilityIds.Forms.DROPDOWN_OPTIONS.forEach { option ->
            FormsRobot.selectDropdownOption(option)
                .assertDropdownContains(option)
        }
    }

    @RegressionTest
    @Test
    fun activeButtonOpensAlertAndClosesWithAllThreeButtons() {
        val title = str(UiR.string.forms_alert_title)
        val message = str(UiR.string.forms_alert_message)
        val buttons = listOf(
            str(UiR.string.forms_alert_ask_later),
            str(UiR.string.forms_alert_cancel),
            str(UiR.string.alert_ok),
        )
        FormsRobot.open()
        buttons.forEach { buttonLabel ->
            FormsRobot.tapActiveButton()
            AlertRobot.assertMessageContains(message)
                .tapButton(buttonLabel)
                .assertNoDialogWithText(title)
        }
    }

    @RegressionTest
    @Test
    fun inactiveButtonRemainsDisabledAndShowsNoAlert() {
        FormsRobot.open()
            .assertInactiveButtonDisabled()
            .tapInactiveButton()
        AlertRobot.assertNoDialogWithText(str(UiR.string.forms_alert_title))
    }
}
