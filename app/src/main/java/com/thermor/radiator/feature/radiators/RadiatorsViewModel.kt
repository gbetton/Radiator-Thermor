package com.thermor.radiator.feature.radiators

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.thermor.radiator.appContainer
import com.thermor.radiator.feature.radiators.autostop.AutoStops
import com.thermor.radiator.feature.radiators.data.CommandError
import com.thermor.radiator.feature.radiators.data.CommandResult
import com.thermor.radiator.feature.radiators.data.OperatingState
import com.thermor.radiator.feature.radiators.data.Radiator
import com.thermor.radiator.feature.radiators.data.RadiatorController
import com.thermor.radiator.feature.radiators.data.RadiatorRepository
import com.thermor.radiator.feature.radiators.data.RadiatorsError
import com.thermor.radiator.feature.radiators.data.RadiatorsResult
import com.thermor.radiator.feature.radiators.notification.RadiatorStatusNotifier
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalTime
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** What the radiator list shows. */
data class RadiatorsUiState(
    val radiators: List<Radiator> = emptyList(),
    /** True until the first answer from the server, success or failure. */
    val isLoading: Boolean = true,
    /** True while a refresh asked by the user is running. */
    val isRefreshing: Boolean = false,
    /** Error of the last attempt. The radiators of the last successful attempt stay displayed. */
    val error: RadiatorsError? = null,
    /** Radiators with a command sent and not yet confirmed or failed. */
    val pendingCommands: Set<String> = emptySet(),
    /** Setpoints chosen by the user and not confirmed yet, by radiator. They are not the radiator's setpoint. */
    val draftSetpoints: Map<String, Double> = emptyMap(),
    /** Why the last command failed, by radiator. Cleared by the next command on that radiator. */
    val commandErrors: Map<String, CommandError> = emptyMap(),
    /** End time of each radiator, after which it is turned off automatically. */
    val endTimes: Map<String, LocalTime> = emptyMap(),
    /** Radiators whose automatic stop is scheduled. */
    val scheduledStops: Set<String> = emptySet(),
    /** End time of each radiator's last automatic stop that failed, until the user acts on that radiator. */
    val failedStops: Map<String, LocalTime> = emptyMap(),
    /** True when the app should send the user to the "Alarms & reminders" settings, once. */
    val askExactAlarmPermission: Boolean = false,
)

/** Told once the user has changed a radiator's end time: how long the radiator will stay on. */
data class EndTimeNotice(
    val radiatorId: String,
    val title: String,
    val remaining: java.time.Duration,
)

/** What a radiator card shows about the commands sent to its radiator. */
data class RadiatorCommandState(
    /** A command was sent and is not confirmed yet. */
    val isPending: Boolean = false,
    /** Setpoint chosen with − and +, not confirmed yet. */
    val draftSetpoint: Double? = null,
    /** Why the last command failed. */
    val error: CommandError? = null,
)

/**
 * Loads the radiators, keeps them up to date while the list is visible, and sends the user's commands.
 * A command changes the displayed state only once the radiator confirms it.
 */
class RadiatorsViewModel(
    private val repository: RadiatorRepository,
    private val controller: RadiatorController,
    private val statusNotifier: RadiatorStatusNotifier,
    private val autoStops: AutoStops,
    private val refreshInterval: Duration = DEFAULT_REFRESH_INTERVAL,
    private val setpointDelay: Duration = DEFAULT_SETPOINT_DELAY,
) : ViewModel() {
    private val _uiState = MutableStateFlow(RadiatorsUiState())
    val uiState: StateFlow<RadiatorsUiState> = _uiState.asStateFlow()

    init {
        // The status bar icon follows every new list of radiators: loads and confirmed commands.
        // Nothing is known before the first answer, so the icon is left as it is until then.
        viewModelScope.launch {
            _uiState
                .filter { !it.isLoading }
                .map { it.radiators }
                .distinctUntilChanged()
                .collect { statusNotifier.update(it) }
        }
    }

    /** Called when the user grants the notification permission, so the icon shows without waiting. */
    fun onNotificationPermissionGranted() {
        val state = _uiState.value
        if (!state.isLoading) statusNotifier.update(state.radiators)
    }

    /** Called when the user signs out: the status icon no longer reflects an account. */
    fun onSignOut() {
        statusNotifier.clear()
    }

    /** Serializes loads, so a refresh asked by the user never overlaps an automatic one. */
    private val loadMutex = Mutex()

    private val endTimeNoticeChannel = Channel<EndTimeNotice>(Channel.BUFFERED)

    /** One notice each time the user changes an end time, shown once by the screen. */
    val endTimeNotices: Flow<EndTimeNotice> = endTimeNoticeChannel.receiveAsFlow()

    /** Setpoint commands waiting for the user to stop pressing − or +, by radiator. */
    private val setpointJobs = mutableMapOf<String, Job>()

    /** Turns a radiator on or off. Ignored while a command is already running on that radiator. */
    fun setPower(
        radiatorId: String,
        on: Boolean,
    ) {
        if (radiatorId in _uiState.value.pendingCommands) return
        _uiState.clearFailedStop(autoStops, radiatorId)
        viewModelScope.launch {
            val result = sendCommand(radiatorId) { controller.setPower(radiatorId, on) }
            if (result == CommandResult.Success) {
                _uiState.updateRadiator(radiatorId) {
                    it.copy(operatingState = if (on) OperatingState.ON else OperatingState.OFF)
                }
                // Turning a radiator on from the app schedules its stop at its end time; turning it off cancels it.
                val radiator = _uiState.value.radiators.firstOrNull { it.id == radiatorId }
                if (on && radiator != null) _uiState.armAutoStop(autoStops) { arm(radiatorId, radiator.title) }
                if (!on) autoStops.disarm(radiatorId)
                _uiState.refreshAutoStops(autoStops)
            }
        }
    }

    /**
     * Moves the chosen setpoint by [steps] of 0.5 °C, within what the radiator accepts. The command is sent
     * once the user has stopped pressing for [setpointDelay], so repeated presses send a single command.
     */
    fun changeSetpoint(
        radiatorId: String,
        steps: Int,
    ) {
        val state = _uiState.value
        val radiator = state.radiators.firstOrNull { it.id == radiatorId } ?: return
        val range = radiator.setpointRange ?: return
        _uiState.clearFailedStop(autoStops, radiatorId)
        val current = state.draftSetpoints[radiatorId] ?: radiator.setpoint ?: range.start
        val chosen = (current + steps * SETPOINT_STEP).coerceIn(range)
        _uiState.update {
            it.copy(
                draftSetpoints = it.draftSetpoints + (radiatorId to chosen),
                commandErrors = it.commandErrors - radiatorId,
            )
        }
        setpointJobs.remove(radiatorId)?.cancel()
        setpointJobs[radiatorId] =
            viewModelScope.launch {
                delay(setpointDelay)
                val result = sendCommand(radiatorId) { controller.setSetpoint(radiatorId, chosen) }
                if (result == CommandResult.Success) _uiState.updateRadiator(radiatorId) { it.copy(setpoint = chosen) }
                // Keep a newer choice made while this one was being sent; it has its own command.
                _uiState.update { ui ->
                    if (ui.draftSetpoints[radiatorId] != chosen) {
                        ui
                    } else {
                        ui.copy(draftSetpoints = ui.draftSetpoints - radiatorId)
                    }
                }
            }
    }

    /** Changes the radiator's end time and schedules its stop at that time. */
    fun setEndTime(
        radiatorId: String,
        endTime: LocalTime,
    ) {
        val radiator = _uiState.value.radiators.firstOrNull { it.id == radiatorId } ?: return
        _uiState.clearFailedStop(autoStops, radiatorId)
        val remaining = _uiState.armAutoStop(autoStops) { setEndTime(radiatorId, radiator.title, endTime) }
        _uiState.refreshAutoStops(autoStops)
        endTimeNoticeChannel.trySend(EndTimeNotice(radiatorId, radiator.title, remaining))
    }

    /** Called once the app has sent the user to the "Alarms & reminders" settings. */
    fun onExactAlarmPermissionAsked() {
        _uiState.update { it.copy(askExactAlarmPermission = false) }
    }

    /**
     * Marks the radiator busy while [command] runs, and records its error if it fails. The busy mark is
     * removed even when the command is cancelled, for example by a newer setpoint press.
     */
    private suspend fun sendCommand(
        radiatorId: String,
        command: suspend () -> CommandResult,
    ): CommandResult {
        _uiState.update {
            it.copy(pendingCommands = it.pendingCommands + radiatorId, commandErrors = it.commandErrors - radiatorId)
        }
        val result =
            try {
                command()
            } finally {
                _uiState.update { it.copy(pendingCommands = it.pendingCommands - radiatorId) }
            }
        if (result is CommandResult.Failure) {
            _uiState.update { it.copy(commandErrors = it.commandErrors + (radiatorId to result.error)) }
        }
        return result
    }

    /** Refresh asked by the user, for example with pull to refresh or a retry button. */
    fun refresh() {
        if (_uiState.value.isRefreshing) return
        _uiState.update { it.copy(isRefreshing = true) }
        viewModelScope.launch { load() }
    }

    /**
     * Loads the radiators now, then again every [refreshInterval], until the caller is cancelled.
     * The screen calls it while it is visible, so nothing is polled in the background.
     */
    suspend fun keepRefreshed() {
        while (true) {
            load()
            delay(refreshInterval)
        }
    }

    private suspend fun load() {
        loadMutex.withLock {
            val result = repository.radiators()
            _uiState.update { state ->
                when (result) {
                    is RadiatorsResult.Success -> {
                        state.copy(radiators = result.radiators, isLoading = false, isRefreshing = false, error = null)
                    }

                    is RadiatorsResult.Failure -> {
                        state.copy(isLoading = false, isRefreshing = false, error = result.error)
                    }
                }
            }
            _uiState.refreshAutoStops(autoStops)
        }
    }

    companion object {
        /** Often enough to follow changes made elsewhere, rarely enough to stay well within Overkiz rate limits. */
        val DEFAULT_REFRESH_INTERVAL = 60.seconds

        /** Time without pressing − or + before the chosen setpoint is sent. */
        val DEFAULT_SETPOINT_DELAY = 2.seconds

        /** Thermor radiators accept setpoints by steps of 0.5 °C. */
        const val SETPOINT_STEP = 0.5

        val Factory =
            viewModelFactory {
                initializer {
                    val container = appContainer()
                    RadiatorsViewModel(
                        container.radiatorRepository,
                        container.radiatorController,
                        container.radiatorStatusNotifier,
                        container.autoStop,
                    )
                }
            }
    }
}

/**
 * Schedules a stop with [arm] and returns what it returns, then asks once for the exact alarm permission if
 * stops cannot be on time.
 */
private fun <T> MutableStateFlow<RadiatorsUiState>.armAutoStop(
    autoStops: AutoStops,
    arm: AutoStops.() -> T,
): T {
    val result = autoStops.arm()
    if (autoStops.shouldAskExactAlarmPermission()) update { it.copy(askExactAlarmPermission = true) }
    return result
}

/** The user acts on the radiator again: its failed stop no longer needs to be shown. */
private fun MutableStateFlow<RadiatorsUiState>.clearFailedStop(
    autoStops: AutoStops,
    radiatorId: String,
) {
    autoStops.clearFailedStop(radiatorId)
    update { it.copy(failedStops = it.failedStops - radiatorId) }
}

/** Reads the end times, scheduled and failed stops again, for example after a stop went off in the background. */
private fun MutableStateFlow<RadiatorsUiState>.refreshAutoStops(autoStops: AutoStops) {
    update { state ->
        val stops = state.radiators.associate { it.id to autoStops.state(it.id) }
        state.copy(
            endTimes = stops.mapValues { it.value.endTime },
            scheduledStops = stops.filterValues { it.scheduled }.keys,
            failedStops = stops.mapNotNull { (id, stop) -> stop.failedStop?.let { id to it } }.toMap(),
        )
    }
}

private fun MutableStateFlow<RadiatorsUiState>.updateRadiator(
    radiatorId: String,
    change: (Radiator) -> Radiator,
) {
    update { state -> state.copy(radiators = state.radiators.map { if (it.id == radiatorId) change(it) else it }) }
}
