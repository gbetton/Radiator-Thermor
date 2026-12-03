package com.gbetton.radiator.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.gbetton.radiator.appContainer
import com.gbetton.radiator.feature.login.data.CredentialStore
import com.gbetton.radiator.feature.radiators.autostop.AutoStops
import com.gbetton.radiator.feature.radiators.data.Radiator
import com.gbetton.radiator.feature.radiators.notification.RadiatorStatusScheduler
import com.gbetton.radiator.feature.settings.data.RadiatorRemoval
import com.gbetton.radiator.feature.settings.data.RefreshInterval
import com.gbetton.radiator.feature.settings.data.RefreshIntervalStore
import com.gbetton.radiator.feature.settings.data.RemovalError
import com.gbetton.radiator.feature.settings.data.RemovalResult
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the settings screen shows. */
data class SettingsUiState(
    val refreshInterval: RefreshInterval = RefreshInterval.DEFAULT,
    /** False when no credentials are remembered: the background check cannot sign in, so it does not run. */
    val backgroundCheckEnabled: Boolean = true,
    /** The account's radiators, as the radiator list shows them, without those removed from here. */
    val radiators: List<Radiator> = emptyList(),
    /** The radiator the user asked to remove, while the confirmation dialog shows. */
    val radiatorToRemove: Radiator? = null,
    /** The radiator being removed, while the server works. */
    val removingId: String? = null,
    /** Name of the last radiator removed, for the confirmation message. */
    val removedName: String? = null,
    val removalError: RemovalError? = null,
    /** Radiators whose automatic stop is scheduled, while the dialog explains why the user cannot log out. */
    val logoutBlockedBy: List<String> = emptyList(),
)

/**
 * Loads and saves the settings, applies a new refresh interval to the background check, and removes radiators
 * from the account after the user confirms.
 */
class SettingsViewModel(
    private val intervalStore: RefreshIntervalStore,
    private val credentialStore: CredentialStore,
    private val statusScheduler: RadiatorStatusScheduler,
    private val removal: RadiatorRemoval,
    private val autoStops: AutoStops,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    /** Radiators removed from here, hidden until the radiator list no longer has them. */
    private val removedIds = mutableSetOf<String>()

    private val _removals = Channel<String>(Channel.BUFFERED)

    /** Whether the settings show: the outcome of a removal that ends after they close is not kept for later. */
    private var isShown = false

    /**
     * The id of each radiator removed, for the radiator list to refresh. It is sent even when the removal ends
     * after the settings have closed, since this view model outlives them.
     */
    val removals: Flow<String> = _removals.receiveAsFlow()

    private val _logouts = Channel<Unit>(Channel.CONFLATED)

    /** Sent when the user may log out: the app then goes back to the login screen. */
    val logouts: Flow<Unit> = _logouts.receiveAsFlow()

    init {
        viewModelScope.launch {
            val (interval, enabled) =
                withContext(ioDispatcher) { intervalStore.load() to (credentialStore.load() != null) }
            _uiState.update { it.copy(refreshInterval = interval, backgroundCheckEnabled = enabled) }
        }
    }

    fun onRefreshIntervalSelected(interval: RefreshInterval) {
        _uiState.update { it.copy(refreshInterval = interval) }
        viewModelScope.launch {
            withContext(ioDispatcher) {
                intervalStore.save(interval)
                // Without remembered credentials the check is stopped; it picks the interval up when it starts.
                if (credentialStore.load() != null) statusScheduler.start()
            }
        }
    }

    /** Called with the radiators of the radiator list, each time it changes. */
    fun onRadiatorsChanged(radiators: List<Radiator>) {
        removedIds.retainAll(radiators.map { it.id }.toSet())
        _uiState.update { state -> state.copy(radiators = radiators.filterNot { it.id in removedIds }) }
    }

    /** Opens the confirmation dialog for [radiator]. */
    fun askRemoval(radiator: Radiator) {
        _uiState.update { it.copy(radiatorToRemove = radiator, removalError = null, removedName = null) }
    }

    fun cancelRemoval() {
        _uiState.update { it.copy(radiatorToRemove = null) }
    }

    /** Called when the settings open. */
    fun onShow() {
        isShown = true
    }

    /**
     * Called when the settings close. The view model outlives the screen, so the outcome of the last removal
     * and an open dialog are cleared: they do not show again when the settings open next.
     */
    fun onLeave() {
        isShown = false
        _uiState.update {
            it.copy(radiatorToRemove = null, removedName = null, removalError = null, logoutBlockedBy = emptyList())
        }
    }

    /**
     * Logs out, unless automatic stops are scheduled: they sign in again with the remembered credentials to
     * turn the radiators off, which a logout would prevent. The dialog then names those radiators.
     */
    fun requestLogout() {
        viewModelScope.launch {
            // The saved stops, not the list shown, which can be empty or out of date.
            val blockedBy = withContext(ioDispatcher) { autoStops.scheduledStopTitles }
            if (blockedBy.isEmpty()) _logouts.send(Unit) else _uiState.update { it.copy(logoutBlockedBy = blockedBy) }
        }
    }

    fun dismissLogoutBlocked() {
        _uiState.update { it.copy(logoutBlockedBy = emptyList()) }
    }

    /** Removes the radiator of the confirmation dialog from the account. */
    fun confirmRemoval() {
        val state = _uiState.value
        val radiator = state.radiatorToRemove ?: return
        if (state.removingId != null) return
        _uiState.update { it.copy(radiatorToRemove = null, removingId = radiator.id, removalError = null) }
        viewModelScope.launch {
            when (val result = removal.remove(radiator.id)) {
                RemovalResult.Success -> {
                    removedIds += radiator.id
                    // Its automatic stop has nothing left to stop.
                    withContext(ioDispatcher) { autoStops.disarm(radiator.id) }
                    _removals.send(radiator.id)
                    _uiState.update { current ->
                        current.copy(
                            radiators = current.radiators.filterNot { it.id == radiator.id },
                            removingId = null,
                            removedName = radiator.displayName.takeIf { isShown },
                        )
                    }
                }

                is RemovalResult.Failure -> {
                    _uiState.update { it.copy(removingId = null, removalError = result.error.takeIf { isShown }) }
                }
            }
        }
    }

    companion object {
        val Factory =
            viewModelFactory {
                initializer {
                    val container = appContainer()
                    SettingsViewModel(
                        container.refreshIntervalStore,
                        container.credentialStore,
                        container.radiatorStatusScheduler,
                        container.radiatorRemoval,
                        container.autoStop,
                    )
                }
            }
    }
}

/** The room, followed by the radiator's own name when it has one that differs, as « Salon · Radiateur fenêtre ». */
val Radiator.displayName: String
    get() = listOfNotNull(room, name.takeIf { it != room }).joinToString(" · ").ifEmpty { name }
