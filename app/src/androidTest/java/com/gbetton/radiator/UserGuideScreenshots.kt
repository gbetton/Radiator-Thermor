package com.gbetton.radiator

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.core.graphics.scale
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gbetton.radiator.feature.addbridge.AddBridgeActions
import com.gbetton.radiator.feature.addbridge.AddBridgeScreen
import com.gbetton.radiator.feature.addbridge.AddBridgeStep
import com.gbetton.radiator.feature.addbridge.AddBridgeUiState
import com.gbetton.radiator.feature.addradiator.AddRadiatorActions
import com.gbetton.radiator.feature.addradiator.AddRadiatorScreen
import com.gbetton.radiator.feature.addradiator.AddRadiatorStep
import com.gbetton.radiator.feature.addradiator.AddRadiatorUiState
import com.gbetton.radiator.feature.addradiator.data.Room
import com.gbetton.radiator.feature.createaccount.CreateAccountActions
import com.gbetton.radiator.feature.createaccount.CreateAccountScreen
import com.gbetton.radiator.feature.createaccount.CreateAccountUiState
import com.gbetton.radiator.feature.login.LoginActions
import com.gbetton.radiator.feature.login.LoginScreen
import com.gbetton.radiator.feature.login.LoginUiState
import com.gbetton.radiator.feature.login.ReconnectingScreen
import com.gbetton.radiator.feature.passwordreset.PasswordResetActions
import com.gbetton.radiator.feature.passwordreset.PasswordResetScreen
import com.gbetton.radiator.feature.passwordreset.PasswordResetStep
import com.gbetton.radiator.feature.passwordreset.PasswordResetUiState
import com.gbetton.radiator.feature.radiators.EndTimeNotice
import com.gbetton.radiator.feature.radiators.RadiatorsActions
import com.gbetton.radiator.feature.radiators.RadiatorsScreen
import com.gbetton.radiator.feature.radiators.RadiatorsUiState
import com.gbetton.radiator.feature.radiators.data.OperatingState
import com.gbetton.radiator.feature.radiators.data.Radiator
import com.gbetton.radiator.feature.settings.SettingsScreen
import com.gbetton.radiator.feature.settings.SettingsUiState
import com.gbetton.radiator.feature.settings.data.RefreshInterval
import com.gbetton.radiator.ui.theme.EmbersBackground
import com.gbetton.radiator.ui.theme.RadiatorTheme
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.Duration
import java.time.LocalTime
import java.util.Locale

/**
 * Captures the screenshots of the user guide in README.md, with made-up radiators so no real account
 * shows. It runs only when asked, through `scripts/update-user-guide-screenshots.sh`, which passes the
 * `userGuide` argument and copies the images to `docs/user-guide/`.
 */
@RunWith(AndroidJUnit4::class)
class UserGuideScreenshots {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val outputDir by lazy {
        File(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null), OUTPUT_DIR)
    }

    private val defaultLocale = Locale.getDefault()

    @Before
    fun setUp() {
        assumeTrue(InstrumentationRegistry.getArguments().getString(ARGUMENT) == "true")
        // The app is in French: the temperatures use the French decimal comma, whatever the device language.
        Locale.setDefault(Locale.FRANCE)
        outputDir.mkdirs()
    }

    @After
    fun tearDown() {
        // The other test classes run in the same process: give them back the device language.
        Locale.setDefault(defaultLocale)
    }

    @Test
    fun login() =
        capture("login") {
            LoginScreen(
                state =
                    LoginUiState(
                        username = DEMO_EMAIL,
                        password = "demo-password",
                        rememberCredentials = true,
                        hasSavedCredentials = true,
                    ),
                actions = LoginActions(),
                modifier = it,
            )
        }

    @Test
    fun reconnecting() = capture("reconnecting") { ReconnectingScreen(modifier = it) }

    @Test
    fun radiators() =
        capture("radiators") {
            RadiatorsScreen(
                state = demoRadiatorsState,
                actions = RadiatorsActions(),
                modifier = it,
            )
        }

    @Test
    fun endTime() =
        capture("end-time") {
            RadiatorsScreen(
                state = demoRadiatorsState,
                actions = RadiatorsActions(),
                modifier = it,
                endTimeNotice = EndTimeNotice(BEDROOM_ID, "Chambre", Duration.ofHours(2).plusMinutes(30)),
            )
        }

    @Test
    fun setpointChange() =
        capture("setpoint-change") {
            RadiatorsScreen(
                state =
                    demoRadiatorsState.copy(
                        pendingCommands = setOf(BEDROOM_ID),
                        draftSetpoints = mapOf(BEDROOM_ID to 20.5),
                    ),
                actions = RadiatorsActions(),
                modifier = it,
            )
        }

    @Test
    fun settings() =
        capture("settings") {
            SettingsScreen(
                state = SettingsUiState(refreshInterval = RefreshInterval.THIRTY_MINUTES, radiators = demoRadiators),
                onBack = {},
                onRefreshIntervalSelected = {},
                modifier = it,
            )
        }

    @Test
    fun addBridgePrepare() =
        capture("add-bridge-1-prepare") {
            AddBridgeScreen(
                state = AddBridgeUiState(step = AddBridgeStep.PREPARE),
                actions = AddBridgeActions(),
                modifier = it,
            )
        }

    @Test
    fun addBridgePin() =
        capture("add-bridge-2-pin") {
            AddBridgeScreen(
                state = AddBridgeUiState(step = AddBridgeStep.PIN, pin = "123456789012"),
                actions = AddBridgeActions(),
                modifier = it,
            )
        }

    @Test
    fun addRadiatorPrepare() = captureAddRadiator("add-radiator-1-prepare", AddRadiatorUiState())

    @Test
    fun addRadiatorSearch() =
        captureAddRadiator("add-radiator-2-search", AddRadiatorUiState(step = AddRadiatorStep.SEARCH, isLoading = true))

    @Test
    fun addRadiatorRoom() =
        captureAddRadiator(
            "add-radiator-3-room",
            AddRadiatorUiState(
                step = AddRadiatorStep.ROOM,
                rooms = listOf(Room("office", "Bureau"), Room("kitchen", "Cuisine")),
                selectedRoomOid = "office",
            ),
        )

    private fun captureAddRadiator(
        name: String,
        state: AddRadiatorUiState,
    ) = capture(name) { AddRadiatorScreen(state = state, actions = AddRadiatorActions(), modifier = it) }

    @Test
    fun createAccount() =
        capture("create-account") {
            CreateAccountScreen(
                state =
                    CreateAccountUiState(
                        email = DEMO_EMAIL,
                        password = "new-password",
                        confirmation = "new-password",
                        termsAccepted = true,
                    ),
                actions = CreateAccountActions(),
                modifier = it,
            )
        }

    @Test
    fun passwordResetEmail() = capturePasswordReset("password-reset-1-email", PasswordResetUiState(email = DEMO_EMAIL))

    @Test
    fun passwordResetCode() =
        capturePasswordReset(
            "password-reset-2-code",
            PasswordResetUiState(step = PasswordResetStep.CODE, email = DEMO_EMAIL, code = "123456"),
        )

    @Test
    fun passwordResetNewPassword() =
        capturePasswordReset(
            "password-reset-3-new-password",
            PasswordResetUiState(
                step = PasswordResetStep.NEW_PASSWORD,
                email = DEMO_EMAIL,
                password = "new-password",
                confirmation = "new-password",
            ),
        )

    private fun capturePasswordReset(
        name: String,
        state: PasswordResetUiState,
    ) = capture(name) { PasswordResetScreen(state = state, actions = PasswordResetActions(), modifier = it) }

    /** Shows [screen] as the app does, over the embers background, and saves it as `<name>.png`. */
    private fun capture(
        name: String,
        screen: @Composable (Modifier) -> Unit,
    ) {
        // A fixed clock, so animations such as the progress indicator are captured at the same, visible point.
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            RadiatorTheme {
                EmbersBackground(modifier = Modifier.fillMaxSize()) {
                    Scaffold(containerColor = Color.Transparent) { padding -> screen(Modifier.padding(padding)) }
                }
            }
        }
        composeRule.mainClock.advanceTimeBy(ANIMATION_TIME_MS)
        val bitmap = composeRule.onRoot().captureToImage().asAndroidBitmap()
        // Half size is sharp enough in the README and keeps the images small in the repository.
        val scaled = bitmap.scale(bitmap.width / 2, bitmap.height / 2)
        File(outputDir, "$name.png").outputStream().use { scaled.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private companion object {
        const val ARGUMENT = "userGuide"
        const val OUTPUT_DIR = "user-guide"
        const val DEMO_EMAIL = "jane@example.com"
        const val BEDROOM_ID = "io://demo/2#1"

        /** Far enough into the progress indicator's animation for its arc to be clearly visible. */
        const val ANIMATION_TIME_MS = 900L

        val demoRadiators =
            listOf(
                demoRadiator("io://demo/1#1", "Radiateur fenêtre", "Salon", OperatingState.ON, 20.5, 21.0),
                demoRadiator("io://demo/5#1", "Radiateur porte", "Salon", OperatingState.ON, 20.0, 21.0),
                demoRadiator(BEDROOM_ID, "Radiateur", "Chambre", OperatingState.ON, 18.5, 19.0),
                demoRadiator("io://demo/3#1", "Radiateur", "Bureau", OperatingState.OFF, 17.5, 19.0),
                demoRadiator("io://demo/4#1", "Sèche-serviettes", "Salle de bain", OperatingState.OFFLINE, null, null),
            )

        /** The radiators that are on stop at their end time; the bedroom's was just changed. */
        val demoRadiatorsState =
            RadiatorsUiState(
                isLoading = false,
                radiators = demoRadiators,
                endTimes =
                    mapOf(
                        "io://demo/1#1" to LocalTime.of(23, 0),
                        "io://demo/5#1" to LocalTime.of(23, 0),
                        BEDROOM_ID to LocalTime.of(22, 30),
                    ),
                scheduledStops = setOf("io://demo/1#1", "io://demo/5#1", BEDROOM_ID),
            )

        @Suppress("LongParameterList") // A made-up radiator is fully described by its parameters.
        fun demoRadiator(
            id: String,
            name: String,
            room: String,
            state: OperatingState,
            measured: Double?,
            setpoint: Double?,
        ) = Radiator(
            id = id,
            name = name,
            measuredTemperature = measured,
            operatingState = state,
            setpoint = setpoint,
            room = room,
            canSwitchPower = true,
            setpointRange = 7.0..28.0,
        )
    }
}
