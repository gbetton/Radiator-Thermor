package com.gbetton.radiator.feature.settings

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.gbetton.radiator.R
import com.gbetton.radiator.feature.radiators.data.OperatingState
import com.gbetton.radiator.feature.radiators.data.Radiator
import com.gbetton.radiator.feature.settings.data.RefreshInterval
import com.gbetton.radiator.feature.settings.data.RemovalError
import com.gbetton.radiator.ui.theme.RadiatorTheme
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

        composeRule.onNodeWithContentDescription(text(R.string.back)).performClick()

        assertEquals(1, backs)
    }

    private val salon = Radiator("io://g/1#1", "Radiateur fenêtre", 20.0, OperatingState.ON, 21.0, room = "Salon")
    private val bureau = Radiator("io://g/2#1", "Bureau", 18.0, OperatingState.OFF, 19.0, room = "Bureau")

    private fun showRemoval(
        state: SettingsUiState,
        actions: RadiatorRemovalActions,
    ) {
        composeRule.setContent {
            RadiatorTheme {
                SettingsScreen(
                    state,
                    onBack = {},
                    onRefreshIntervalSelected = {},
                    removalActions = actions,
                )
            }
        }
    }

    @Test
    fun theRadiatorsShowEachWithAButtonToRemoveIt() {
        val asked = mutableListOf<Radiator>()
        showRemoval(
            SettingsUiState(radiators = listOf(salon, bureau)),
            RadiatorRemovalActions(onRemove = { asked += it }),
        )

        composeRule.onNodeWithText(text(R.string.settings_radiators_title)).assertIsDisplayed()
        composeRule.onNodeWithText("Salon · Radiateur fenêtre").assertIsDisplayed()
        composeRule
            .onNodeWithContentDescription(composeRule.activity.getString(R.string.settings_remove_radiator, "Bureau"))
            .performScrollTo()
            .performClick()

        assertEquals(listOf(bureau), asked)
    }

    @Test
    fun withoutRadiatorsTheSectionSaysSo() {
        show(SettingsUiState())

        composeRule.onNodeWithText(text(R.string.settings_radiators_empty)).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun theConfirmationNamesTheRadiatorAndForwardsTheChoice() {
        val clicks = mutableListOf<String>()
        showRemoval(
            SettingsUiState(radiators = listOf(salon), radiatorToRemove = salon),
            RadiatorRemovalActions(onConfirm = { clicks += "confirm" }, onCancel = { clicks += "cancel" }),
        )

        composeRule
            .onNodeWithText(composeRule.activity.getString(R.string.settings_remove_title, "Salon · Radiateur fenêtre"))
            .assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.settings_remove_text)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.settings_remove_cancel)).performClick()
        composeRule.onNodeWithText(text(R.string.settings_remove_confirm)).performClick()

        assertEquals(listOf("cancel", "confirm"), clicks)
    }

    @Test
    fun theOutcomeOfARemovalShows() {
        var state by mutableStateOf(SettingsUiState(removedName = "Bureau"))
        composeRule.setContent { RadiatorTheme { SettingsScreen(state, onBack = {}, onRefreshIntervalSelected = {}) } }

        composeRule
            .onNodeWithText(composeRule.activity.getString(R.string.settings_radiator_removed, "Bureau"))
            .performScrollTo()
            .assertIsDisplayed()

        state = SettingsUiState(removalError = RemovalError.SESSION_EXPIRED)
        composeRule
            .onNodeWithText(
                text(R.string.settings_remove_error_session_expired),
            ).performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun theLogoutIconIsForwarded() {
        var logouts = 0
        composeRule.setContent {
            RadiatorTheme {
                SettingsScreen(
                    SettingsUiState(),
                    onBack = {},
                    onRefreshIntervalSelected = {},
                    logoutActions = LogoutActions(onLogOut = { logouts++ }),
                )
            }
        }

        composeRule.onNodeWithContentDescription(text(R.string.settings_log_out)).performClick()

        assertEquals(1, logouts)
    }

    @Test
    fun scheduledStopsShowWhyTheUserCannotLogOut() {
        var dismissed = 0
        composeRule.setContent {
            RadiatorTheme {
                SettingsScreen(
                    SettingsUiState(logoutBlockedBy = listOf("Salon", "Chambre")),
                    onBack = {},
                    onRefreshIntervalSelected = {},
                    logoutActions = LogoutActions(onDismiss = { dismissed++ }),
                )
            }
        }

        composeRule.onNodeWithText(text(R.string.settings_log_out_blocked_title)).assertIsDisplayed()
        composeRule
            .onNodeWithText(composeRule.activity.getString(R.string.settings_log_out_blocked_text, "Salon, Chambre"))
            .assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.settings_log_out_blocked_ok)).performClick()

        assertEquals(1, dismissed)
    }
}
