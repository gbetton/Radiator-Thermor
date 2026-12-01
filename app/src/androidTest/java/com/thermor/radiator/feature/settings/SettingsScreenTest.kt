package com.thermor.radiator.feature.settings

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.thermor.radiator.R
import com.thermor.radiator.feature.settings.data.RefreshInterval
import com.thermor.radiator.ui.theme.RadiatorTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SettingsScreenTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun text(id: Int) = composeRule.activity.getString(id)

    private fun show(
        state: SettingsUiState,
        onBack: () -> Unit = {},
        onRefreshIntervalSelected: (RefreshInterval) -> Unit = {},
    ) {
        composeRule.setContent {
            RadiatorTheme { SettingsScreen(state, onBack, onRefreshIntervalSelected) }
        }
    }

    @Test
    fun theSavedIntervalIsSelected() {
        show(SettingsUiState(refreshInterval = RefreshInterval.THIRTY_MINUTES))

        composeRule.onNodeWithText(text(R.string.settings_refresh_interval_15_minutes)).assertIsNotSelected()
        composeRule.onNodeWithText(text(R.string.settings_refresh_interval_30_minutes)).assertIsSelected()
        composeRule.onNodeWithText(text(R.string.settings_refresh_interval_1_hour)).assertIsNotSelected()
        composeRule.onNodeWithText(text(R.string.settings_refresh_interval_disabled)).assertDoesNotExist()
    }

    @Test
    fun tappingAnIntervalSelectsIt() {
        val selected = mutableListOf<RefreshInterval>()
        show(SettingsUiState(), onRefreshIntervalSelected = { selected += it })

        composeRule.onNodeWithText(text(R.string.settings_refresh_interval_1_hour)).performClick()

        assertEquals(listOf(RefreshInterval.ONE_HOUR), selected)
    }

    @Test
    fun withoutRememberedCredentialsAnExplanationShows() {
        show(SettingsUiState(backgroundCheckEnabled = false))

        composeRule.onNodeWithText(text(R.string.settings_refresh_interval_disabled)).assertIsDisplayed()
    }

    @Test
    fun theBackButtonLeavesTheScreen() {
        var backs = 0
        show(SettingsUiState(), onBack = { backs++ })

        composeRule.onNodeWithContentDescription(text(R.string.settings_back)).performClick()

        assertEquals(1, backs)
    }
}
