package com.thermor.radiator.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.thermor.radiator.RadiatorApplication
import com.thermor.radiator.feature.login.data.CredentialStore
import com.thermor.radiator.feature.radiators.notification.RadiatorStatusScheduler
import com.thermor.radiator.feature.settings.data.RefreshInterval
import com.thermor.radiator.feature.settings.data.RefreshIntervalStore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the settings screen shows. */
data class SettingsUiState(
    val refreshInterval: RefreshInterval = RefreshInterval.DEFAULT,
    /** False when no credentials are remembered: the background check cannot sign in, so it does not run. */
    val backgroundCheckEnabled: Boolean = true,
)

/** Loads and saves the settings, and applies a new refresh interval to the background check. */
class SettingsViewModel(
    private val intervalStore: RefreshIntervalStore,
    private val credentialStore: CredentialStore,
    private val statusScheduler: RadiatorStatusScheduler,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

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

    companion object {
        val Factory =
            viewModelFactory {
                initializer {
                    val container = (checkNotNull(this[APPLICATION_KEY]) as RadiatorApplication).container
                    SettingsViewModel(
                        container.refreshIntervalStore,
                        container.credentialStore,
                        container.radiatorStatusScheduler,
                    )
                }
            }
    }
}
