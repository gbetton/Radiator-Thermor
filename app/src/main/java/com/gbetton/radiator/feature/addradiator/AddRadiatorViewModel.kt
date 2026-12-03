package com.gbetton.radiator.feature.addradiator

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.gbetton.radiator.appContainer
import com.gbetton.radiator.feature.addradiator.data.FoundRadiator
import com.gbetton.radiator.feature.addradiator.data.PairingError
import com.gbetton.radiator.feature.addradiator.data.PairingResult
import com.gbetton.radiator.feature.addradiator.data.RadiatorPairing
import com.gbetton.radiator.feature.addradiator.data.Room
import com.gbetton.radiator.feature.addradiator.data.RoomChoice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Steps of the add flow, in order. */
enum class AddRadiatorStep {
    /** The user opens the radiator's connection screen. */
    PREPARE,

    /** The bridge looks for the radiator. */
    SEARCH,

    /** The user chooses the radiator's room. */
    ROOM,
}

data class AddRadiatorUiState(
    val step: AddRadiatorStep = AddRadiatorStep.PREPARE,
    val isLoading: Boolean = false,
    /** Why the last search or addition failed. The flow then starts again from [AddRadiatorStep.PREPARE]. */
    val error: PairingError? = null,
    /** Rooms the radiator can go in. */
    val rooms: List<Room> = emptyList(),
    /** Chosen room, or null for a new room named [newRoomName]. */
    val selectedRoomOid: String? = null,
    val newRoomName: String = "",
    /** True when the user asked to add the radiator to a new room without naming it. */
    val roomNameMissing: Boolean = false,
    /** URL of the radiator once added: the screen then goes back to the list. */
    val addedRadiatorUrl: String? = null,
)

/**
 * Adds a radiator: searches for it, then puts it in the chosen room. A radiator found but not added,
 * because the user leaves, is abandoned in [backgroundScope], which outlives this view model.
 */
class AddRadiatorViewModel(
    private val pairing: RadiatorPairing,
    private val backgroundScope: CoroutineScope,
) : ViewModel() {
    private val _uiState = MutableStateFlow(AddRadiatorUiState())
    val uiState: StateFlow<AddRadiatorUiState> = _uiState.asStateFlow()

    /** The radiator found by the last search, until it is added or abandoned. */
    private var found: FoundRadiator? = null

    private var searchJob: Job? = null

    private var addJob: Job? = null

    fun search() {
        if (_uiState.value.isLoading) return
        _uiState.update { it.copy(step = AddRadiatorStep.SEARCH, isLoading = true, error = null) }
        searchJob =
            viewModelScope.launch {
                when (val result = pairing.search()) {
                    is PairingResult.Success -> {
                        found = result.value
                        _uiState.update {
                            it.copy(
                                step = AddRadiatorStep.ROOM,
                                isLoading = false,
                                rooms = result.value.freeRooms,
                                selectedRoomOid =
                                    result.value.freeRooms
                                        .firstOrNull()
                                        ?.oid,
                            )
                        }
                    }

                    is PairingResult.Failure -> {
                        _uiState.update {
                            it.copy(
                                step = AddRadiatorStep.PREPARE,
                                isLoading = false,
                                error = result.error,
                            )
                        }
                    }
                }
            }
    }

    /** Chooses the room with this id, or a new room when [oid] is null. */
    fun selectRoom(oid: String?) {
        _uiState.update { it.copy(selectedRoomOid = oid, roomNameMissing = false) }
    }

    fun onNewRoomNameChange(name: String) {
        _uiState.update { it.copy(newRoomName = name, roomNameMissing = false) }
    }

    /** Puts the radiator found in the chosen room, which finishes the pairing. */
    fun add() {
        val radiator = found
        val room = chosenRoom()
        if (radiator == null || room == null || _uiState.value.isLoading) return
        _uiState.update { it.copy(isLoading = true, error = null) }
        // Either way the pairing is over: added, or undone by the failure.
        found = null
        addJob = viewModelScope.launch { finishAdding(radiator, room) }
    }

    private suspend fun finishAdding(
        radiator: FoundRadiator,
        room: RoomChoice,
    ) {
        when (val result = pairing.add(radiator, room)) {
            is PairingResult.Success -> {
                _uiState.update { it.copy(isLoading = false, addedRadiatorUrl = radiator.deviceUrls.first()) }
            }

            is PairingResult.Failure -> {
                _uiState.update { it.copy(step = AddRadiatorStep.PREPARE, isLoading = false, error = result.error) }
            }
        }
    }

    /**
     * The room chosen by the user, or null for a new room without a name, which sets
     * [AddRadiatorUiState.roomNameMissing].
     */
    private fun chosenRoom(): RoomChoice? {
        val state = _uiState.value
        val name = state.newRoomName.trim()
        return when {
            state.selectedRoomOid != null -> RoomChoice.Existing(state.selectedRoomOid)
            name.isNotEmpty() -> RoomChoice.New(name)
            else -> null.also { _uiState.update { it.copy(roomNameMissing = true) } }
        }
    }

    /**
     * Called when the user leaves the flow: a search stops, and a radiator found but not added is abandoned.
     * Returns false, and leaves nothing, while the radiator is being added: stopping then could leave it half
     * paired, and the list must learn once it is added.
     */
    fun leave(): Boolean {
        val adding = addJob?.isActive == true
        if (!adding) {
            searchJob?.cancel()
            found?.let { radiator ->
                found = null
                backgroundScope.launch { pairing.abandon(radiator) }
            }
        }
        return !adding
    }

    override fun onCleared() {
        leave()
    }

    companion object {
        val Factory =
            viewModelFactory {
                initializer {
                    val container = appContainer()
                    AddRadiatorViewModel(container.radiatorPairing, container.applicationScope)
                }
            }
    }
}
