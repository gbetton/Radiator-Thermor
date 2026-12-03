package com.gbetton.radiator.ui.theme

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Scaffold
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EmbersBackgroundTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun contentInATransparentScaffoldUsesLightText() {
        var contentColor = Color.Unspecified
        composeRule.setContent {
            RadiatorTheme {
                EmbersBackground {
                    Scaffold(containerColor = Color.Transparent) { innerPadding ->
                        Box(modifier = Modifier.padding(innerPadding)) {
                            contentColor = LocalContentColor.current
                        }
                    }
                }
            }
        }

        composeRule.runOnIdle {
            assertTrue("text over the embers should be light", contentColor.luminance() > LIGHT_LUMINANCE)
        }
    }

    private companion object {
        const val LIGHT_LUMINANCE = 0.5f
    }
}
