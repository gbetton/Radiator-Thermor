package com.thermor.radiator.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RadiatorThemeTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun themeIsDarkWhateverTheSystemSetting() {
        var background = Color.Unspecified
        var onBackground = Color.Unspecified
        composeRule.setContent {
            RadiatorTheme {
                background = MaterialTheme.colorScheme.background
                onBackground = MaterialTheme.colorScheme.onBackground
            }
        }

        composeRule.runOnIdle {
            assertTrue("background should be dark", background.luminance() < DARK_LUMINANCE)
            assertTrue("text should be light", onBackground.luminance() > LIGHT_LUMINANCE)
        }
    }

    private companion object {
        const val DARK_LUMINANCE = 0.2f
        const val LIGHT_LUMINANCE = 0.5f
    }
}
