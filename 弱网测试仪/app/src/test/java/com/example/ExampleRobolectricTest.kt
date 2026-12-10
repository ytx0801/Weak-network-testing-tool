package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `read app name from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("弱网测试仪", appName)
    }

    @Test
    fun `console renders monitoring dashboard and save preset flow`() {
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("vpn_toggle_button").assertIsDisplayed()
        composeRule.onNodeWithTag("network_monitor_dashboard").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("save_preset_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("save_preset_name_input").performTextInput("测试场景A")
        composeRule.onNodeWithTag("confirm_save_preset_button").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("nav_profiles").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("测试场景A").assertIsDisplayed()
    }
}
