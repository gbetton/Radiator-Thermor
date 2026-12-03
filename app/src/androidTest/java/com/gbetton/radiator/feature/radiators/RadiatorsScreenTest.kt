package com.gbetton.radiator.feature.radiators

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.gbetton.radiator.R
import com.gbetton.radiator.feature.radiators.data.CommandError
import com.gbetton.radiator.feature.radiators.data.OperatingState
import com.gbetton.radiator.feature.radiators.data.Radiator
import com.gbetton.radiator.feature.radiators.data.RadiatorsError
import com.gbetton.radiator.feature.radiators.data.withMove
import com.gbetton.radiator.ui.theme.RadiatorTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.text.NumberFormat
import java.time.LocalTime
import java.util.Locale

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
        // The sign-out button was removed from the top bar (#41).
        composeRule.onNodeWithText("Déconnexion").assertDoesNotExist()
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
    fun temperaturesUseFrenchNumberFormattingOnAFrenchDevice() {
        val deviceLocale = Locale.getDefault()
        Locale.setDefault(Locale.FRANCE)
        try {
            show(
                RadiatorsUiState(
                    isLoading = false,
                    radiators = listOf(Radiator("io://g/1#1", "Salon", 19.5, OperatingState.ON, 21.0)),
                ),
            )

            composeRule.onNodeWithText(text(R.string.radiators_temperature, "19,5")).assertIsDisplayed()
            composeRule
                .onNodeWithContentDescription(
                    text(R.string.radiators_measured_description, text(R.string.radiators_temperature, "19,5")),
                ).assertExists()
        } finally {
            Locale.setDefault(deviceLocale)
        }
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

    private val salon =
        Radiator(
            id = "io://g/1#1",
            name = "Radiateur 1",
            measuredTemperature = 19.5,
            operatingState = OperatingState.ON,
            setpoint = 21.0,
            room = "Salon",
            canSwitchPower = true,
            setpointRange = 7.0..28.0,
        )

    @Test
    fun switchAndStepButtonsSendCommandsForTheirRadiator() {
        val sent = mutableListOf<String>()
        show(
            RadiatorsUiState(isLoading = false, radiators = listOf(salon)),
            RadiatorsActions(
                onPowerChange = { id, on -> sent += "power $id $on" },
                onSetpointStep = { id, steps -> sent += "setpoint $id $steps" },
            ),
        )

        composeRule.onNodeWithContentDescription(text(R.string.radiators_power_description, "Salon")).performClick()
        composeRule.onNodeWithContentDescription(text(R.string.radiators_setpoint_increase)).performClick()
        composeRule.onNodeWithContentDescription(text(R.string.radiators_setpoint_decrease)).performClick()

        assertEquals(
            listOf("power ${salon.id} false", "setpoint ${salon.id} 1", "setpoint ${salon.id} -1"),
            sent,
        )
    }

    @Test
    fun pendingCommandShowsProgressInsteadOfTheSwitchAndTheChosenSetpoint() {
        show(
            RadiatorsUiState(
                isLoading = false,
                radiators = listOf(salon),
                pendingCommands = setOf(salon.id),
                draftSetpoints = mapOf(salon.id to 22.5),
            ),
        )

        composeRule.onNodeWithContentDescription(text(R.string.radiators_command_pending)).assertIsDisplayed()
        composeRule
            .onNodeWithContentDescription(
                text(R.string.radiators_power_description, "Salon"),
            ).assertDoesNotExist()
        composeRule.onNodeWithText(temperature(22.5)).assertIsDisplayed()
        composeRule.onNodeWithText(temperature(21.0)).assertDoesNotExist()
    }

    @Test
    fun failedCommandIsReportedOnItsRadiator() {
        show(
            RadiatorsUiState(
                isLoading = false,
                radiators = listOf(salon),
                commandErrors = mapOf(salon.id to CommandError.NO_CONFIRMATION),
            ),
        )

        composeRule.onNodeWithText(text(R.string.radiators_command_error_no_confirmation)).assertIsDisplayed()
        composeRule.onNodeWithText(temperature(21.0)).assertIsDisplayed()
    }

    @Test
    fun setpointCannotGoBeyondTheRadiatorRange() {
        show(RadiatorsUiState(isLoading = false, radiators = listOf(salon.copy(setpoint = 28.0))))

        composeRule.onNodeWithContentDescription(text(R.string.radiators_setpoint_increase)).assertIsNotEnabled()
        composeRule.onNodeWithContentDescription(text(R.string.radiators_setpoint_decrease)).assertIsEnabled()
    }

    @Test
    fun offlineRadiatorSaysSoWithoutControlsOrTemperatures() {
        show(
            RadiatorsUiState(
                isLoading = false,
                radiators =
                    listOf(
                        salon.copy(
                            room = "Entrée",
                            operatingState = OperatingState.OFFLINE,
                            measuredTemperature = null,
                            setpoint = 19.5,
                        ),
                    ),
            ),
        )

        composeRule.onNodeWithText("Entrée").assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.radiators_state_offline)).assertIsDisplayed()
        composeRule
            .onNodeWithContentDescription(
                text(R.string.radiators_power_description, "Entrée"),
            ).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(text(R.string.radiators_setpoint_increase)).assertDoesNotExist()
        composeRule.onNodeWithText(text(R.string.radiators_temperature_unknown)).assertDoesNotExist()
    }

    @Test
    fun endTimeChipShowsOnlyOnRadiatorsThatAreOnAndGreysWhenNoStopIsScheduled() {
        val off = salon.copy(id = "io://g/2#1", room = "Bureau", operatingState = OperatingState.OFF)
        show(
            RadiatorsUiState(
                isLoading = false,
                radiators = listOf(salon, off),
                endTimes = mapOf(salon.id to LocalTime.of(23, 0), off.id to LocalTime.of(23, 0)),
                scheduledStops = emptySet(),
            ),
        )

        composeRule
            .onNodeWithContentDescription(
                text(R.string.radiators_end_time_not_scheduled, "23:00"),
            ).assertIsDisplayed()
        composeRule.onAllNodesWithText(text(R.string.radiators_end_time_chip, "23:00")).assertCountEquals(1)
    }

    private fun showChip(
        endTime: LocalTime,
        onEndTimeChange: (LocalTime) -> Unit,
    ) {
        composeRule.setContent {
            RadiatorTheme {
                EndTimeChip(endTime = endTime, stopScheduled = true, onEndTimeChange = onEndTimeChange)
            }
        }
    }

    @Test
    fun choosingAnEndTimeOnTheDialSchedulesTheStop() {
        val chosen = mutableListOf<LocalTime>()
        showChip(LocalTime.of(21, 30)) { chosen += it }

        composeRule.onNodeWithContentDescription(text(R.string.radiators_end_time_scheduled, "21:30")).performClick()
        composeRule.onNodeWithText(text(R.string.radiators_end_time_title)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.radiators_end_time_confirm)).performClick()

        assertEquals(listOf(LocalTime.of(21, 30)), chosen)
    }

    @Test
    fun anyEndTimeCanBeConfirmedEvenOneAlreadyPassedToday() {
        val chosen = mutableListOf<LocalTime>()
        showChip(LocalTime.of(0, 30)) { chosen += it }

        composeRule.onNodeWithContentDescription(text(R.string.radiators_end_time_scheduled, "00:30")).performClick()
        composeRule.onNodeWithText(text(R.string.radiators_end_time_confirm)).assertIsEnabled().performClick()

        assertEquals(listOf(LocalTime.of(0, 30)), chosen)
    }

    @Test
    fun endTimeNoticeShowsAboveTheCardOfTheRadiatorChanged() {
        val bureau = salon.copy(id = "io://g/2#1", room = "Bureau")
        composeRule.setContent {
            RadiatorTheme {
                RadiatorsScreen(
                    state = RadiatorsUiState(isLoading = false, radiators = listOf(bureau, salon)),
                    actions = RadiatorsActions(),
                    endTimeNotice = EndTimeNotice(salon.id, "Salon", java.time.Duration.ofMinutes(150)),
                )
            }
        }

        val notice = composeRule.onNodeWithText("Salon restera allumé encore 2 h 30.")
        notice.assertIsDisplayed()
        val noticeTop = notice.fetchSemanticsNode().boundsInRoot.top
        val salonTop =
            composeRule
                .onNodeWithText("Salon")
                .fetchSemanticsNode()
                .boundsInRoot.top
        val bureauTop =
            composeRule
                .onNodeWithText("Bureau")
                .fetchSemanticsNode()
                .boundsInRoot.top
        assertTrue("above the Salon card", noticeTop < salonTop)
        assertTrue("after the Bureau card", noticeTop > bureauTop)
    }

    @Test
    fun aFailedAutomaticStopShowsOnItsRadiatorCard() {
        show(
            RadiatorsUiState(
                isLoading = false,
                radiators = listOf(salon),
                failedStops = mapOf(salon.id to LocalTime.of(23, 0)),
            ),
        )

        composeRule.onNodeWithText("L’arrêt de 23:00 a échoué.").assertIsDisplayed()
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

    @Test
    fun thePlusIconStartsAddingARadiator() {
        var adds = 0
        show(RadiatorsUiState(isLoading = false), RadiatorsActions(onAddRadiator = { adds++ }))

        composeRule.onNodeWithContentDescription(text(R.string.radiators_add)).performClick()

        assertEquals(1, adds)
    }

    @Test
    fun aRadiatorJustAddedIsAnnounced() {
        composeRule.setContent {
            RadiatorTheme {
                RadiatorsScreen(
                    state = RadiatorsUiState(isLoading = false),
                    actions = RadiatorsActions(),
                    radiatorAdded = true,
                )
            }
        }

        composeRule.onNodeWithText(text(R.string.radiators_added)).assertIsDisplayed()
    }

    @Test
    fun theSettingsIconOpensTheSettings() {
        var opens = 0
        show(RadiatorsUiState(isLoading = false), RadiatorsActions(onOpenSettings = { opens++ }))

        composeRule.onNodeWithContentDescription(text(R.string.radiators_open_settings)).performClick()

        assertEquals(1, opens)
    }

    private val salonOn = Radiator("io://g/1#1", "Radiateur", 19.5, OperatingState.ON, 21.0, room = "Salon")
    private val chambreOn = Radiator("io://g/2#1", "Radiateur", 19.0, OperatingState.ON, 20.0, room = "Chambre")
    private val bureauOff = Radiator("io://g/3#1", "Radiateur", 18.0, OperatingState.OFF, 17.0, room = "Bureau")

    /** Shows the list and applies moves as the view model does, so the cards really move. */
    private fun showReorderable(radiators: List<Radiator>): () -> List<String> {
        var state by mutableStateOf(RadiatorsUiState(isLoading = false, radiators = radiators))
        composeRule.setContent {
            RadiatorTheme {
                RadiatorsScreen(
                    state = state,
                    actions =
                        RadiatorsActions(
                            onMove = { from, to ->
                                state.orderedRadiators.withMove(from, to)?.let { moved ->
                                    state = state.copy(order = moved.map { it.id })
                                }
                            },
                        ),
                )
            }
        }
        return { state.orderedRadiators.map { it.title } }
    }

    /** Long-presses the card showing [title], then drags it by [cards] card heights (negative: upwards). */
    private fun dragCard(
        title: String,
        cards: Float,
    ) {
        card(title).performTouchInput {
            down(center)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + LONG_PRESS_MARGIN_MILLIS)
            repeat(DRAG_STEPS) {
                moveBy(Offset(0f, height * cards / DRAG_STEPS))
                advanceEventTime(DRAG_STEP_MILLIS)
            }
            up()
        }
        composeRule.waitForIdle()
    }

    private fun card(title: String) =
        composeRule.onNode(
            SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions) and hasAnyDescendant(hasText(title)),
        )

    private fun customActions(title: String) =
        card(title).fetchSemanticsNode().config.getOrElse(SemanticsActions.CustomActions) { emptyList() }

    @Test
    fun aCardDraggedAfterALongPressMovesWithinItsGroup() {
        val order = showReorderable(listOf(salonOn, chambreOn, bureauOff))
        assertEquals(listOf("Chambre", "Salon", "Bureau"), order())

        dragCard("Salon", cards = -1.5f)

        assertEquals(listOf("Salon", "Chambre", "Bureau"), order())
    }

    @Test
    fun aCardCannotBeDraggedIntoAnotherGroup() {
        val order = showReorderable(listOf(salonOn, chambreOn, bureauOff))

        dragCard("Bureau", cards = -2f)

        assertEquals(listOf("Chambre", "Salon", "Bureau"), order())
    }

    @Test
    fun talkBackCanMoveACardUpOrDownWithinItsGroupOnly() {
        val order = showReorderable(listOf(salonOn, chambreOn, bureauOff))
        val up = text(R.string.radiators_move_up)
        val down = text(R.string.radiators_move_down)

        assertEquals(listOf(down), customActions("Chambre").map { it.label })
        assertEquals(listOf(up), customActions("Salon").map { it.label })
        // Alone in its group: nothing to swap with.
        card("Bureau").assert(
            SemanticsMatcher("has no move action") {
                it.config.getOrElse(SemanticsActions.CustomActions) { emptyList() }.isEmpty()
            },
        )

        customActions("Chambre").single().action()
        composeRule.waitForIdle()

        assertEquals(listOf("Salon", "Chambre", "Bureau"), order())
    }

    private companion object {
        const val LONG_PRESS_MARGIN_MILLIS = 200L
        const val DRAG_STEPS = 10
        const val DRAG_STEP_MILLIS = 50L
    }
}
