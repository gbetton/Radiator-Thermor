package com.thermor.radiator

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Instrumented smoke test proving the app launches on a device or emulator. */
@RunWith(AndroidJUnit4::class)
class MainActivityTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun loginPageIsDisplayedOnLaunch() {
        val title = composeRule.activity.getString(R.string.login_title)
        composeRule.onNodeWithText(title).assertIsDisplayed()
    }
}
