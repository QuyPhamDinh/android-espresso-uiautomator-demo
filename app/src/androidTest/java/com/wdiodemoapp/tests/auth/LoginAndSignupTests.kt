package com.wdiodemoapp.tests.auth

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.wdiodemoapp.framework.rules.AppHybridTestRule
import com.wdiodemoapp.framework.screens.AlertRobot
import com.wdiodemoapp.framework.screens.LoginRobot
import com.wdiodemoapp.testshared.LoginTest
import com.wdiodemoapp.testshared.SmokeTest
import com.wdiodemoapp.testshared.TestData
import com.wdiodemoapp.uiresources.R as UiR
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@LoginTest
@SmokeTest
@RunWith(AndroidJUnit4::class)
class LoginAndSignupTests {

    @get:Rule
    val app = AppHybridTestRule()

    private fun str(resId: Int): String =
        InstrumentationRegistry.getInstrumentation().targetContext.getString(resId)

    @Test
    fun successfulLoginShowsSuccessAlertAndDismisses() {
        val title = str(UiR.string.alert_login_title)
        val user = TestData.user()
        LoginRobot.open()
            .login(user.email, user.password)

        AlertRobot.assertTitleOrMessageContains(title)
            .tapButton(str(UiR.string.alert_ok))
            .assertNoDialogWithText(title)
    }

    @Test
    fun successfulSignupShowsSignedUpAlertAndDismisses() {
        val title = str(UiR.string.alert_signup_title)
        val user = TestData.user { email = "signup@webdriver.io" }
        LoginRobot.open()
            .signUp(user.email, user.password)

        AlertRobot.assertTitleOrMessageContains(title)
            .tapButton(str(UiR.string.alert_ok))
            .assertNoDialogWithText(title)
    }
}
