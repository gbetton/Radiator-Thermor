package com.gbetton.radiator.feature.addradiator.data

import com.gbetton.radiator.core.network.OVERKIZ_API_URL
import com.gbetton.radiator.feature.radiators.data.OverkizDevice
import com.gbetton.radiator.feature.radiators.data.UI_CLASS_HEATING_SYSTEM
import com.gbetton.radiator.feature.radiators.data.withSubPlaces
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import java.io.IOException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Pairs an io radiator through the account's Cozytouch bridge with the steps of the Cozytouch app: the
 * bridge sends its key to the radiator showing its connection screen, discovers it, then, once the radiator
 * is in a room, gives it the system key. Each step is an Overkiz execution, followed through the events
 * until it is COMPLETED or FAILED. A pairing that does not finish puts the bridge back on its own key.
 * [client] must be the one used to log in, so its cookie jar holds the session cookie.
 */
class OverkizRadiatorPairing(
    client: OkHttpClient,
    overkizApiUrl: HttpUrl = OVERKIZ_API_URL.toHttpUrl(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val pollInterval: Duration = 1.seconds,
    private val executionTimeout: Duration = 3.minutes,
    private val newDeviceTimeout: Duration = 30.seconds,
) : RadiatorPairing {
    private val setup: OverkizSetupApi
    private val io: OverkizIoApi

    init {
        val http = OverkizHttp(client, overkizApiUrl)
        setup = OverkizSetupApi(http)
        io = OverkizIoApi(http)
    }

    override suspend fun search(): PairingResult<FoundRadiator> {
        var gatewayId: String? = null
        var result: PairingResult<FoundRadiator>? = null
        try {
            result =
                call {
                    val id = setup.gateways().firstOrNull()?.gatewayId ?: throw PairingException(PairingError.NO_BRIDGE)
                    gatewayId = id
                    val known = setup.devices().map { it.deviceURL }.toSet()
                    execute(onFailure = ::propagateError, onTimeout = PairingError.NOT_FOUND) {
                        io.propagateTransferKey(id)
                    }
                    execute(onFailure = { PairingError.NOT_FOUND }, onTimeout = PairingError.NOT_FOUND) {
                        io.discoverInSystem(id)
                    }
                    found(id, newDevices(known))
                }
            return result
        } finally {
            // Unless a radiator is handed over, the bridge goes back on its own key: after a failure, and after a
            // cancellation, even one that comes as the search ends and loses its result. Reverting is harmless
            // when no key was transferred.
            val id = gatewayId
            if (result !is PairingResult.Success && id != null) {
                withContext(ioDispatcher + NonCancellable) { revertQuietly(id) }
            }
        }
    }

    override suspend fun add(
        radiator: FoundRadiator,
        room: RoomChoice,
    ): PairingResult<Unit> =
        call {
            var createdRoomOid: String? = null
            var finished = false
            try {
                val roomOid =
                    when (room) {
                        is RoomChoice.Existing -> room.oid
                        is RoomChoice.New -> createRoom(radiator.homeOid, room.name).also { createdRoomOid = it }
                    }
                radiator.deviceUrls.forEach { setup.relocate(it, roomOid) }
                val addresses = radiator.deviceUrls.map { it.ioAddress() }.distinct()
                execute { io.sendIoKeyToDevices(radiator.gatewayId, addresses) }
                finished = true
            } finally {
                // A failed or cancelled addition undoes what it did: the key, and the room it created.
                if (!finished) {
                    withContext(NonCancellable) {
                        revertQuietly(radiator.gatewayId)
                        createdRoomOid?.let { deleteRoomQuietly(it) }
                    }
                }
            }
        }

    override suspend fun abandon(radiator: FoundRadiator) {
        withContext(ioDispatcher + NonCancellable) { revertQuietly(radiator.gatewayId) }
    }

    /** Runs [block] on the IO dispatcher and turns its exceptions into a [PairingResult.Failure]. */
    private suspend fun <T> call(block: suspend () -> T): PairingResult<T> =
        withContext(ioDispatcher) {
            try {
                PairingResult.Success(block())
            } catch (e: PairingException) {
                PairingResult.Failure(e.error)
            } catch (_: IOException) {
                PairingResult.Failure(PairingError.NETWORK)
            }
        }

    private fun deleteRoomQuietly(oid: String) {
        try {
            setup.deleteRoom(oid)
        } catch (_: PairingException) {
            // The empty room stays: the user can delete it in the Cozytouch app.
        } catch (_: IOException) {
            // Same.
        }
    }

    private suspend fun revertQuietly(gatewayId: String) {
        try {
            execute { io.revertToCurrentKey(gatewayId) }
        } catch (_: PairingException) {
            // Nothing more to do: the bridge keeps working with the devices it already knows.
        } catch (_: IOException) {
            // Same: the next pairing starts by sending the key again.
        }
    }

    /**
     * Starts an execution with [start] and waits until it ends. A listener is registered first, so no event
     * is missed. [onFailure] tells the error for the failure type Overkiz reports, and [onTimeout] the error when
     * the execution does not end in time.
     */
    private suspend fun execute(
        onFailure: (String?) -> PairingError = { PairingError.FAILED },
        onTimeout: PairingError = PairingError.FAILED,
        start: () -> String,
    ) {
        val listenerId = io.registerListener()
        try {
            val execId = start()
            val end =
                withTimeoutOrNull(executionTimeout) {
                    var end: OverkizIoApi.OverkizEvent? = null
                    while (end == null) {
                        end = io.fetchEvents(listenerId).lastOrNull { it.ends(execId) }
                        if (end == null) delay(pollInterval)
                    }
                    end
                } ?: throw PairingException(onTimeout)
            if (end.newState == STATE_FAILED) throw PairingException(onFailure(end.failureType))
        } finally {
            try {
                io.unregisterListener(listenerId)
            } catch (_: IOException) {
                // The listener expires on its own after a few minutes without fetches.
            } catch (_: PairingException) {
                // Same, for an error answer: the step itself has ended, and its outcome stands.
            }
        }
    }

    /** The devices that were not in [known], waiting for Overkiz to list them after the discovery. */
    private suspend fun newDevices(known: Set<String>): List<OverkizDevice> =
        withTimeoutOrNull(newDeviceTimeout) {
            var added = emptyList<OverkizDevice>()
            while (added.isEmpty()) {
                added = setup.devices().filter { it.deviceURL !in known }
                if (added.isEmpty()) delay(pollInterval)
            }
            added
        }.orEmpty()

    /** Checks that [added] is a single io radiator, and lists the rooms it can go in. */
    private fun found(
        gatewayId: String,
        added: List<OverkizDevice>,
    ): FoundRadiator {
        val problem =
            when {
                added.isEmpty() -> PairingError.NOT_FOUND
                added.map { it.deviceURL.substringBefore('#') }.distinct().size > 1 -> PairingError.SEVERAL_RADIATORS
                added.none { it.isIoRadiator() } -> PairingError.UNSUPPORTED
                else -> null
            }
        if (problem != null) throw PairingException(problem)
        val home = setup.home()
        // The radiator found does not count: the bridge may already have put it back in its former room.
        val addedUrls = added.map { it.deviceURL }.toSet()
        val takenRooms =
            setup
                .devices()
                .filter { it.isIoRadiator() && it.deviceURL !in addedUrls }
                .mapNotNull { it.placeOID }
                .toSet()
        val freeRooms =
            home.subPlaces
                .flatMap { it.withSubPlaces() }
                .filter { it.oid !in takenRooms }
                .map { Room(it.oid, it.label) }
        return FoundRadiator(gatewayId, added.map { it.deviceURL }, home.oid, freeRooms)
    }

    /** Creates the room and returns its id, reading the places again when Overkiz does not tell it. */
    private fun createRoom(
        homeOid: String,
        name: String,
    ): String {
        val before =
            setup
                .home()
                .withSubPlaces()
                .map { it.oid }
                .toSet()
        return setup.createRoom(homeOid, name)
            ?: setup
                .home()
                .withSubPlaces()
                .firstOrNull { it.oid !in before && it.label == name }
                ?.oid
            ?: throw PairingException(PairingError.SERVICE_UNAVAILABLE)
    }

    private companion object {
        const val EXECUTION_STATE_CHANGED = "ExecutionStateChangedEvent"
        const val STATE_COMPLETED = "COMPLETED"
        const val STATE_FAILED = "FAILED"

        /** Failure type of the key transfer when several radiators show their connection screen at once. */
        const val SEVERAL_REMOTE_CONTROLLERS = "TRANFER_KEY_MULTI_REMOTE_CONTROLLER"

        fun propagateError(failureType: String?): PairingError =
            if (failureType == SEVERAL_REMOTE_CONTROLLERS) PairingError.SEVERAL_RADIATORS else PairingError.NOT_FOUND

        fun OverkizIoApi.OverkizEvent.ends(execId: String): Boolean =
            name == EXECUTION_STATE_CHANGED && this.execId == execId && newState in setOf(STATE_COMPLETED, STATE_FAILED)

        fun OverkizDevice.isIoRadiator(): Boolean = deviceURL.startsWith("io://") && uiClass == UI_CLASS_HEATING_SYSTEM

        /** The io address of a device: the last part of its URL, before the `#` (io://gateway/address#1). */
        fun String.ioAddress(): String = substringBefore('#').substringAfterLast('/')
    }
}
