package com.gbetton.radiator.feature.addradiator

import com.gbetton.radiator.feature.addradiator.data.FoundRadiator
import com.gbetton.radiator.feature.addradiator.data.PairingError
import com.gbetton.radiator.feature.addradiator.data.PairingResult
import com.gbetton.radiator.feature.addradiator.data.RadiatorPairing
import com.gbetton.radiator.feature.addradiator.data.Room
import com.gbetton.radiator.feature.addradiator.data.RoomChoice
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

// setMain and resetMain are still marked experimental in kotlinx-coroutines-test.
@OptIn(ExperimentalCoroutinesApi::class)
class AddRadiatorViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val pairing = FakePairing()
    private val radiator =
        FoundRadiator(
            gatewayId = "gateway",
            deviceUrls = listOf("io://gateway/222222#1", "io://gateway/222222#2"),
            homeOid = "home",
            freeRooms = listOf(Room("bureau", "Bureau"), Room("chambre", "Chambre")),
        )

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun TestScope.createViewModel() = AddRadiatorViewModel(pairing, backgroundScope)

    @Test
    fun `starts on the preparation step`() =
        runTest(dispatcher) {
            val state = createViewModel().uiState.value

            assertEquals(AddRadiatorStep.PREPARE, state.step)
            assertFalse(state.isLoading)
        }

    @Test
    fun `a search shows its progress, then the free rooms with the first one chosen`() =
        runTest(dispatcher) {
            val answer = CompletableDeferred<PairingResult<FoundRadiator>>()
            pairing.searchAnswer = answer
            val viewModel = createViewModel()

            viewModel.search()
            runCurrent()
            assertEquals(AddRadiatorStep.SEARCH, viewModel.uiState.value.step)
            assertTrue(viewModel.uiState.value.isLoading)

            answer.complete(PairingResult.Success(radiator))
            runCurrent()

            val state = viewModel.uiState.value
            assertEquals(AddRadiatorStep.ROOM, state.step)
            assertFalse(state.isLoading)
            assertEquals(radiator.freeRooms, state.rooms)
            assertEquals("bureau", state.selectedRoomOid)
        }

    @Test
    fun `without a free room, a new room is chosen`() =
        runTest(dispatcher) {
            pairing.searchAnswer = CompletableDeferred(PairingResult.Success(radiator.copy(freeRooms = emptyList())))
            val viewModel = createViewModel()

            viewModel.search()
            runCurrent()

            assertNull(viewModel.uiState.value.selectedRoomOid)
        }

    @Test
    fun `a failed search goes back to the preparation step with its error`() =
        runTest(dispatcher) {
            pairing.searchAnswer = CompletableDeferred(PairingResult.Failure(PairingError.NOT_FOUND))
            val viewModel = createViewModel()

            viewModel.search()
            runCurrent()

            assertEquals(AddRadiatorStep.PREPARE, viewModel.uiState.value.step)
            assertEquals(PairingError.NOT_FOUND, viewModel.uiState.value.error)
        }

    @Test
    fun `adding to the chosen room finishes with the radiator's URL`() =
        runTest(dispatcher) {
            pairing.searchAnswer = CompletableDeferred(PairingResult.Success(radiator))
            val viewModel = createViewModel()
            viewModel.search()
            runCurrent()

            viewModel.selectRoom("chambre")
            viewModel.add()
            runCurrent()

            assertEquals(listOf(RoomChoice.Existing("chambre")), pairing.addedTo)
            assertEquals("io://gateway/222222#1", viewModel.uiState.value.addedRadiatorUrl)
        }

    @Test
    fun `a new room needs a name`() =
        runTest(dispatcher) {
            pairing.searchAnswer = CompletableDeferred(PairingResult.Success(radiator))
            val viewModel = createViewModel()
            viewModel.search()
            runCurrent()
            viewModel.selectRoom(null)

            viewModel.add()
            runCurrent()
            assertTrue(viewModel.uiState.value.roomNameMissing)
            assertEquals(emptyList<RoomChoice>(), pairing.addedTo)

            viewModel.onNewRoomNameChange("  Bureau du haut ")
            assertFalse(viewModel.uiState.value.roomNameMissing)
            viewModel.add()
            runCurrent()

            assertEquals(listOf(RoomChoice.New("Bureau du haut")), pairing.addedTo)
        }

    @Test
    fun `a failed addition goes back to the preparation step with its error`() =
        runTest(dispatcher) {
            pairing.searchAnswer = CompletableDeferred(PairingResult.Success(radiator))
            pairing.addAnswer = PairingResult.Failure(PairingError.FAILED)
            val viewModel = createViewModel()
            viewModel.search()
            runCurrent()

            viewModel.add()
            runCurrent()

            assertEquals(AddRadiatorStep.PREPARE, viewModel.uiState.value.step)
            assertEquals(PairingError.FAILED, viewModel.uiState.value.error)
            assertNull(viewModel.uiState.value.addedRadiatorUrl)
        }

    @Test
    fun `leaving after a search abandons the radiator found, once`() =
        runTest(dispatcher) {
            pairing.searchAnswer = CompletableDeferred(PairingResult.Success(radiator))
            val viewModel = createViewModel()
            viewModel.search()
            runCurrent()

            viewModel.leave()
            viewModel.leave()
            runCurrent()

            assertEquals(listOf(radiator), pairing.abandoned)
        }

    @Test
    fun `leaving after the addition abandons nothing`() =
        runTest(dispatcher) {
            pairing.searchAnswer = CompletableDeferred(PairingResult.Success(radiator))
            val viewModel = createViewModel()
            viewModel.search()
            runCurrent()
            viewModel.add()
            runCurrent()

            viewModel.leave()
            runCurrent()

            assertEquals(emptyList<FoundRadiator>(), pairing.abandoned)
        }

    @Test
    fun `leaving is refused while the radiator is being added`() =
        runTest(dispatcher) {
            pairing.searchAnswer = CompletableDeferred(PairingResult.Success(radiator))
            val addition = CompletableDeferred<PairingResult<Unit>>()
            pairing.addDeferred = addition
            val viewModel = createViewModel()
            viewModel.search()
            runCurrent()
            viewModel.add()
            runCurrent()

            assertFalse(viewModel.leave())
            runCurrent()
            assertEquals(emptyList<FoundRadiator>(), pairing.abandoned)

            addition.complete(PairingResult.Success(Unit))
            runCurrent()
            assertEquals("io://gateway/222222#1", viewModel.uiState.value.addedRadiatorUrl)
            assertTrue(viewModel.leave())
        }

    private class FakePairing : RadiatorPairing {
        var searchAnswer = CompletableDeferred<PairingResult<FoundRadiator>>()
        var addAnswer: PairingResult<Unit> = PairingResult.Success(Unit)
        var addDeferred: CompletableDeferred<PairingResult<Unit>>? = null
        val addedTo = mutableListOf<RoomChoice>()
        val abandoned = mutableListOf<FoundRadiator>()

        override suspend fun search() = searchAnswer.await()

        override suspend fun add(
            radiator: FoundRadiator,
            room: RoomChoice,
        ): PairingResult<Unit> {
            addedTo += room
            return addDeferred?.await() ?: addAnswer
        }

        override suspend fun abandon(radiator: FoundRadiator) {
            abandoned += radiator
        }
    }
}
