package com.gbetton.radiator.feature.addbridge

import com.gbetton.radiator.feature.addbridge.data.BridgeError
import com.gbetton.radiator.feature.addbridge.data.BridgePairing
import com.gbetton.radiator.feature.addbridge.data.BridgeResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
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
class AddBridgeViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val pairing = FakePairing()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `an account with a bridge goes on to the radiator flow`() =
        runTest(dispatcher) {
            pairing.hasBridge = BridgeResult.Success(true)
            val viewModel = AddBridgeViewModel(pairing)
            advanceUntilIdle()

            assertTrue(viewModel.uiState.value.hasBridge)
        }

    @Test
    fun `a failed check goes on to the radiator flow, which reports a missing bridge itself`() =
        runTest(dispatcher) {
            pairing.hasBridge = BridgeResult.Failure(BridgeError.NETWORK)
            val viewModel = AddBridgeViewModel(pairing)
            advanceUntilIdle()

            assertTrue(viewModel.uiState.value.hasBridge)
        }

    @Test
    fun `an account without a bridge starts the bridge flow`() =
        runTest(dispatcher) {
            val viewModel = AddBridgeViewModel(pairing)
            assertEquals(AddBridgeStep.CHECK, viewModel.uiState.value.step)
            advanceUntilIdle()

            assertEquals(AddBridgeStep.PREPARE, viewModel.uiState.value.step)
            assertFalse(viewModel.uiState.value.hasBridge)
            viewModel.next()
            assertEquals(AddBridgeStep.PIN, viewModel.uiState.value.step)
        }

    @Test
    fun `the PIN keeps only its 12 digits`() {
        val viewModel = AddBridgeViewModel(pairing)

        viewModel.onPinChange("1234-5678-9012-34")

        assertEquals("123456789012", viewModel.uiState.value.pin)
    }

    @Test
    fun `a scanned QR code fills the PIN in, or says it has none`() {
        val viewModel = AddBridgeViewModel(pairing)

        viewModel.onQrScanned("https://example.com")
        assertEquals(ScanProblem.NO_PIN, viewModel.uiState.value.scanProblem)

        viewModel.onQrScanned("1234-5678-9012")
        assertEquals("123456789012", viewModel.uiState.value.pin)
        assertNull(viewModel.uiState.value.scanProblem)

        viewModel.onScanUnavailable()
        assertEquals(ScanProblem.UNAVAILABLE, viewModel.uiState.value.scanProblem)
    }

    @Test
    fun `an incomplete PIN is flagged without calling the server`() =
        runTest(dispatcher) {
            val viewModel = AddBridgeViewModel(pairing)
            viewModel.onPinChange("12345")
            viewModel.addBridge()
            advanceUntilIdle()

            assertTrue(viewModel.uiState.value.pinIncomplete)
            assertEquals(emptyList<String>(), pairing.added)
        }

    @Test
    fun `a complete PIN adds the bridge, then the flow ends`() =
        runTest(dispatcher) {
            val pending = CompletableDeferred<BridgeResult<Unit>>()
            pairing.pending = pending
            val viewModel = AddBridgeViewModel(pairing)
            viewModel.onPinChange("123456789012")
            viewModel.addBridge()
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.isLoading)

            viewModel.addBridge()
            pending.complete(BridgeResult.Success(Unit))
            advanceUntilIdle()

            assertEquals(listOf("123456789012"), pairing.added)
            assertTrue(viewModel.uiState.value.isDone)
        }

    @Test
    fun `a failure shows its error until the PIN changes`() =
        runTest(dispatcher) {
            pairing.result = BridgeResult.Failure(BridgeError.REJECTED)
            val viewModel = AddBridgeViewModel(pairing)
            viewModel.onPinChange("123456789012")
            viewModel.addBridge()
            advanceUntilIdle()

            assertEquals(BridgeError.REJECTED, viewModel.uiState.value.error)
            assertFalse(viewModel.uiState.value.isDone)
            viewModel.onPinChange("123456789013")
            assertNull(viewModel.uiState.value.error)
        }

    private class FakePairing : BridgePairing {
        var hasBridge: BridgeResult<Boolean> = BridgeResult.Success(false)
        var result: BridgeResult<Unit> = BridgeResult.Success(Unit)
        var pending: CompletableDeferred<BridgeResult<Unit>>? = null
        val added = mutableListOf<String>()

        override suspend fun hasBridge() = hasBridge

        override suspend fun addBridge(pin: String): BridgeResult<Unit> {
            added += pin
            return pending?.await() ?: result
        }
    }
}
