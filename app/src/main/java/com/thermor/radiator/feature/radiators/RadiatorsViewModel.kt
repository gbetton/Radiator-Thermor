package com.thermor.radiator.feature.radiators

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.thermor.radiator.RadiatorApplication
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
)

/**
 * Order of the radiator list: heating radiators first, then those that are off, then those whose state is
 * unknown, then the unreachable ones; by room, then by name, within each group.
 */
fun List<Radiator>.inDisplayOrder(): List<Radiator> =
    sortedWith(
        compareBy<Radiator>(
            { DISPLAY_ORDER.indexOf(it.operatingState) },
            { it.title.lowercase() },
            { it.name.lowercase() },
        ),
    )

private val DISPLAY_ORDER =
    listOf(OperatingState.ON, OperatingState.OFF, OperatingState.UNKNOWN, OperatingState.OFFLINE)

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

    /** Setpoint commands waiting for the user to stop pressing − or +, by radiator. */
    private val setpointJobs = mutableMapOf<String, Job>()

    /** Turns a radiator on or off. Ignored while a command is already running on that radiator. */
    fun setPower(
        radiatorId: String,
        on: Boolean,
    ) {
        if (radiatorId in _uiState.value.pendingCommands) return
        viewModelScope.launch {
            val result = sendCommand(radiatorId) { controller.setPower(radiatorId, on) }
            if (result == CommandResult.Success) {
                updateRadiator(radiatorId) {
                    it.copy(operatingState = if (on) OperatingState.ON else OperatingState.OFF)
                }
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
                if (result == CommandResult.Success) updateRadiator(radiatorId) { it.copy(setpoint = chosen) }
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

    /** Marks the radiator busy while [command] runs, and records its error if it fails. */
    private suspend fun sendCommand(
        radiatorId: String,
        command: suspend () -> CommandResult,
    ): CommandResult {
        _uiState.update {
            it.copy(pendingCommands = it.pendingCommands + radiatorId, commandErrors = it.commandErrors - radiatorId)
        }
        val result = command()
        val error = (result as? CommandResult.Failure)?.error
        _uiState.update {
            it.copy(
                pendingCommands = it.pendingCommands - radiatorId,
                commandErrors = if (error != null) it.commandErrors + (radiatorId to error) else it.commandErrors,
            )
        }
        return result
    }

    private fun updateRadiator(
        radiatorId: String,
        change: (Radiator) -> Radiator,
    ) {
        _uiState.update { state ->
            state.copy(radiators = state.radiators.map { if (it.id == radiatorId) change(it) else it })
        }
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
                    val container = (checkNotNull(this[APPLICATION_KEY]) as RadiatorApplication).container
                    RadiatorsViewModel(
                        container.radiatorRepository,
                        container.radiatorController,
                        container.radiatorStatusNotifier,
                    )
                }
            }
    }
}
