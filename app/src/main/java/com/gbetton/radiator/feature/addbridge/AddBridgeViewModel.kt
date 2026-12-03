package com.gbetton.radiator.feature.addbridge

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.gbetton.radiator.appContainer
import com.gbetton.radiator.feature.addbridge.data.BridgeError
import com.gbetton.radiator.feature.addbridge.data.BridgePairing
import com.gbetton.radiator.feature.addbridge.data.BridgePin
import com.gbetton.radiator.feature.addbridge.data.BridgeResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Steps of the bridge flow, in order. */
enum class AddBridgeStep {
    /** The app checks whether the account already has a bridge. */
    CHECK,

    /** The user plugs the bridge in. */
    PREPARE,

    /** The user types or scans the bridge's PIN, then adds it. */
    PIN,
}

/** Why a scanned QR code gave no PIN. */
enum class ScanProblem {
    /** The QR code holds no PIN. */
    NO_PIN,

    /** The phone cannot scan. */
    UNAVAILABLE,
}

data class AddBridgeUiState(
    val step: AddBridgeStep = AddBridgeStep.CHECK,
    /** The digits typed or scanned, up to 12. */
    val pin: String = "",
    /** True when the user asked to add the bridge with fewer than 12 digits. */
    val pinIncomplete: Boolean = false,
    val scanProblem: ScanProblem? = null,
    val isLoading: Boolean = false,
    val error: BridgeError? = null,
    /** True when the account already has a bridge: the radiator flow opens instead. */
    val hasBridge: Boolean = false,
    /** True once the bridge is added: the radiator flow opens next. */
    val isDone: Boolean = false,
)

/**
 * Adds a Cozytouch bridge to the account. It first checks whether the account has one; if so, or if that check
 * fails, the radiator flow opens instead, which reports a missing bridge itself.
 */
class AddBridgeViewModel(
    private val pairing: BridgePairing,
) : ViewModel() {
    private val _uiState = MutableStateFlow(AddBridgeUiState())
    val uiState: StateFlow<AddBridgeUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val result = pairing.hasBridge()
            _uiState.update {
                if (result is BridgeResult.Success && !result.value) {
                    it.copy(step = AddBridgeStep.PREPARE)
                } else {
                    it.copy(hasBridge = true)
                }
            }
        }
    }

    /** Moves from the instructions to the PIN step. */
    fun next() {
        _uiState.update { it.copy(step = AddBridgeStep.PIN) }
    }

    fun onPinChange(input: String) {
        _uiState.update {
            it.copy(pin = BridgePin.digits(input), pinIncomplete = false, scanProblem = null, error = null)
        }
    }

    /** Fills the PIN in from the text of a scanned QR code. */
    fun onQrScanned(text: String) {
        val pin = BridgePin.fromQrCode(text)
        _uiState.update {
            if (pin == null) {
                it.copy(scanProblem = ScanProblem.NO_PIN)
            } else {
                it.copy(pin = pin, pinIncomplete = false, scanProblem = null, error = null)
            }
        }
    }

    fun onScanUnavailable() {
        _uiState.update { it.copy(scanProblem = ScanProblem.UNAVAILABLE) }
    }

    fun addBridge() {
        val state = _uiState.value
        if (state.isLoading) return
        if (state.pin.length < BridgePin.DIGITS) {
            _uiState.update { it.copy(pinIncomplete = true) }
            return
        }
        _uiState.update { it.copy(isLoading = true, error = null, scanProblem = null) }
        viewModelScope.launch {
            when (val result = pairing.addBridge(state.pin)) {
                is BridgeResult.Success -> _uiState.update { it.copy(isLoading = false, isDone = true) }
                is BridgeResult.Failure -> _uiState.update { it.copy(isLoading = false, error = result.error) }
            }
        }
    }

    companion object {
        val Factory =
            viewModelFactory {
                initializer { AddBridgeViewModel(appContainer().bridgePairing) }
            }
    }
}
