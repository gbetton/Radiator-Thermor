package com.gbetton.radiator.feature.login

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.gbetton.radiator.R
import com.gbetton.radiator.ui.theme.RadiatorTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReconnectingScreenTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun itSaysTheAppIsSigningIn() {
        composeRule.setContent { RadiatorTheme { ReconnectingScreen() } }

        composeRule.onNodeWithText(composeRule.activity.getString(R.string.login_reconnecting)).assertIsDisplayed()
    }
}
