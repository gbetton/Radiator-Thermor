package com.thermor.radiator.feature.radiators

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.thermor.radiator.R
import com.thermor.radiator.feature.radiators.data.OperatingState
import com.thermor.radiator.feature.radiators.data.Radiator
import com.thermor.radiator.feature.radiators.data.RadiatorsError
import com.thermor.radiator.ui.theme.RadiatorTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.text.NumberFormat

@RunWith(AndroidJUnit4::class)
class RadiatorsScreenTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun text(
        id: Int,
        vararg args: Any,
    ) = composeRule.activity.getString(id, *args)

    private fun temperature(celsius: Double): String {
        val number =
            NumberFormat.getNumberInstance().apply {
                minimumFractionDigits = 1
                maximumFractionDigits = 1
            }
        return text(R.string.radiators_temperature, number.format(celsius))
    }

    private fun show(
        state: RadiatorsUiState,
        actions: RadiatorsActions = RadiatorsActions(),
    ) {
        composeRule.setContent { RadiatorTheme { RadiatorsScreen(state = state, actions = actions) } }
    }

    @Test
    fun radiatorShowsTemperatureStateAndSetpointOnlyWhenOn() {
        show(
            RadiatorsUiState(
                isLoading = false,
                radiators =
                    listOf(
                        Radiator("io://g/1#1", "Salon", 19.5, OperatingState.ON, 21.0),
                        Radiator("io://g/2#1", "Bureau", 18.0, OperatingState.OFF, 17.0),
                    ),
            ),
        )

        composeRule.onNodeWithText("Salon").assertIsDisplayed()
        composeRule.onNodeWithText(temperature(19.5)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.radiators_state_on)).assertIsDisplayed()
        composeRule.onNodeWithText(temperature(21.0)).assertIsDisplayed()
        composeRule
            .onNodeWithContentDescription(text(R.string.radiators_setpoint_description, temperature(21.0)))
            .assertIsDisplayed()

        composeRule.onNodeWithText("Bureau").assertIsDisplayed()
        composeRule.onNodeWithText(temperature(18.0)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.radiators_state_off)).assertIsDisplayed()
        composeRule.onNodeWithText(temperature(17.0)).assertDoesNotExist()
    }

    @Test
    fun radiatorShowsItsRoomAndTheDeviceNameOnlyWhenTheRoomIsShared() {
        show(
            RadiatorsUiState(
                isLoading = false,
                radiators =
                    listOf(
                        Radiator("io://g/1#1", "Radiateur 1", 19.0, OperatingState.OFF, null, room = "Bureau"),
                        Radiator("io://g/2#1", "Radiateur 2", 20.0, OperatingState.OFF, null, room = "Salon"),
                        Radiator("io://g/3#1", "Radiateur 3", 20.0, OperatingState.OFF, null, room = "Salon"),
                    ),
            ),
        )

        composeRule.onNodeWithText("Bureau").assertIsDisplayed()
        composeRule.onNodeWithText("Radiateur 1").assertDoesNotExist()
        composeRule.onAllNodesWithText("Salon").assertCountEquals(2)
        composeRule.onNodeWithText("Radiateur 2").assertIsDisplayed()
        composeRule.onNodeWithText("Radiateur 3").assertIsDisplayed()
    }

    @Test
    fun emptyAccountSaysSo() {
        show(RadiatorsUiState(isLoading = false))

        composeRule.onNodeWithText(text(R.string.radiators_empty)).assertIsDisplayed()
    }

    @Test
    fun networkErrorOffersRetry() {
        var refreshes = 0
        show(
            RadiatorsUiState(isLoading = false, error = RadiatorsError.NETWORK),
            RadiatorsActions(onRefresh = { refreshes++ }),
        )

        composeRule.onNodeWithText(text(R.string.radiators_error_network)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.radiators_retry)).performClick()

        assertEquals(1, refreshes)
    }

    @Test
    fun expiredSessionOffersToSignInAgain() {
        var signOuts = 0
        show(
            RadiatorsUiState(isLoading = false, error = RadiatorsError.SESSION_EXPIRED),
            RadiatorsActions(onSignOut = { signOuts++ }),
        )

        composeRule.onNodeWithText(text(R.string.radiators_sign_in_again)).performClick()

        assertEquals(1, signOuts)
    }
}
