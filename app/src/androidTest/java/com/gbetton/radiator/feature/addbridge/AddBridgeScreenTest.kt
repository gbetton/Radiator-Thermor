package com.gbetton.radiator.feature.addbridge

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.gbetton.radiator.R
import com.gbetton.radiator.feature.addbridge.data.BridgeError
import com.gbetton.radiator.ui.theme.RadiatorTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AddBridgeScreenTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun text(
        id: Int,
        vararg args: Any,
    ) = composeRule.activity.getString(id, *args)

    private fun show(
        state: AddBridgeUiState,
        actions: AddBridgeActions = AddBridgeActions(),
    ) {
        composeRule.setContent { RadiatorTheme { AddBridgeScreen(state = state, actions = actions) } }
    }

    @Test
    fun theCheckShowsWhileTheAccountIsLookedAt() {
        show(AddBridgeUiState())

        composeRule.onNodeWithText(text(R.string.add_bridge_checking)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.step_label, 1, 2)).assertIsDisplayed()
    }

    @Test
    fun theFirstStepExplainsHowToPlugTheBridgeIn() {
        var next = 0
        show(AddBridgeUiState(step = AddBridgeStep.PREPARE), AddBridgeActions(onNext = { next++ }))

        composeRule.onNodeWithText(text(R.string.step_label, 1, 2)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.add_bridge_prepare)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.add_bridge_next)).performClick()

        assertEquals(1, next)
    }

    @Test
    fun theSecondStepShowsThePinGroupedByFourAndForwardsTheActions() {
        val clicks = mutableListOf<String>()
        show(
            AddBridgeUiState(step = AddBridgeStep.PIN, pin = "123456789012"),
            AddBridgeActions(onScan = { clicks += "scan" }, onAdd = { clicks += "add" }),
        )

        composeRule.onNodeWithText(text(R.string.step_label, 2, 2)).assertIsDisplayed()
        composeRule.onNodeWithText("1234-5678-9012").assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.add_bridge_scan)).performClick()
        composeRule.onNodeWithText(text(R.string.add_bridge_submit)).performScrollTo().performClick()

        assertEquals(listOf("scan", "add"), clicks)
    }

    @Test
    fun theProblemsShowTheirMessages() {
        var state by mutableStateOf(AddBridgeUiState(step = AddBridgeStep.PIN, pinIncomplete = true))
        composeRule.setContent { RadiatorTheme { AddBridgeScreen(state, AddBridgeActions()) } }
        composeRule.onNodeWithText(text(R.string.add_bridge_pin_incomplete)).assertIsDisplayed()

        state = AddBridgeUiState(step = AddBridgeStep.PIN, scanProblem = ScanProblem.NO_PIN)
        composeRule.onNodeWithText(text(R.string.add_bridge_scan_no_pin)).performScrollTo().assertIsDisplayed()

        mapOf(
            BridgeError.NETWORK to R.string.add_bridge_error_network,
            BridgeError.SERVICE_UNAVAILABLE to R.string.add_bridge_error_service_unavailable,
            BridgeError.SESSION_EXPIRED to R.string.add_bridge_error_session_expired,
            BridgeError.REJECTED to R.string.add_bridge_error_rejected,
            BridgeError.FAILED to R.string.add_bridge_error_failed,
            BridgeError.TIMEOUT to R.string.add_bridge_error_timeout,
        ).forEach { (error, message) ->
            state = AddBridgeUiState(step = AddBridgeStep.PIN, error = error)
            composeRule.onNodeWithText(text(message)).performScrollTo().assertIsDisplayed()
        }
    }

    @Test
    fun whileTheBridgeIsAddedTheWaitIsExplained() {
        show(AddBridgeUiState(step = AddBridgeStep.PIN, pin = "123456789012", isLoading = true))

        composeRule.onNodeWithText(text(R.string.add_bridge_progress)).performScrollTo().assertIsDisplayed()
    }
}
