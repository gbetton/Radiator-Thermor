package com.thermor.radiator.feature.radiators

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.thermor.radiator.RadiatorApplication
import com.thermor.radiator.feature.radiators.data.Radiator
import com.thermor.radiator.feature.radiators.data.RadiatorRepository
import com.thermor.radiator.feature.radiators.data.RadiatorsError
import com.thermor.radiator.feature.radiators.data.RadiatorsResult
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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
)

/** Loads the radiators and keeps them up to date while the list is visible. */
class RadiatorsViewModel(
    private val repository: RadiatorRepository,
    private val refreshInterval: Duration = DEFAULT_REFRESH_INTERVAL,
) : ViewModel() {
    private val _uiState = MutableStateFlow(RadiatorsUiState())
    val uiState: StateFlow<RadiatorsUiState> = _uiState.asStateFlow()

    /** Serializes loads, so a refresh asked by the user never overlaps an automatic one. */
    private val loadMutex = Mutex()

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

        val Factory =
            viewModelFactory {
                initializer {
                    val container = (checkNotNull(this[APPLICATION_KEY]) as RadiatorApplication).container
                    RadiatorsViewModel(container.radiatorRepository)
                }
            }
    }
}
