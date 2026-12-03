package com.gbetton.radiator.feature.addradiator.data

/**
 * Adds a Thermor radiator connected via io through the account's Cozytouch bridge, in two calls: [search]
 * connects the bridge to the radiator showing its connection screen and finds it, then [add] puts it in a
 * room and finishes the pairing. [abandon] undoes a search the user does not finish.
 */
interface RadiatorPairing {
    suspend fun search(): PairingResult<FoundRadiator>

    suspend fun add(
        radiator: FoundRadiator,
        room: RoomChoice,
    ): PairingResult<Unit>

    suspend fun abandon(radiator: FoundRadiator)
}

/** A radiator found by [RadiatorPairing.search], not added yet. */
data class FoundRadiator(
    /** The Cozytouch bridge that found it. */
    val gatewayId: String,
    /** Its Overkiz devices: the radiator itself, and its temperature sensor if it has one. */
    val deviceUrls: List<String>,
    /** Root place of the account, under which new rooms are created. */
    val homeOid: String,
    /** Rooms the radiator can go in: those without an io radiator yet. */
    val freeRooms: List<Room>,
)

data class Room(
    val oid: String,
    val name: String,
)

/** Where to put the new radiator. */
sealed interface RoomChoice {
    data class Existing(
        val oid: String,
    ) : RoomChoice

    data class New(
        val name: String,
    ) : RoomChoice
}

sealed interface PairingResult<out T> {
    data class Success<T>(
        val value: T,
    ) : PairingResult<T>

    data class Failure(
        val error: PairingError,
    ) : PairingResult<Nothing>
}

enum class PairingError {
    NETWORK,
    SESSION_EXPIRED,
    SERVICE_UNAVAILABLE,

    /** The account has no Cozytouch bridge. */
    NO_BRIDGE,

    /** No new device answered: the radiator was not showing its connection screen, or is out of range. */
    NOT_FOUND,

    /** Several radiators were in connection mode at once: they must be added one by one. */
    SEVERAL_RADIATORS,

    /** The device found is not a Thermor radiator connected via io. */
    UNSUPPORTED,

    /** The bridge reported a failure. */
    FAILED,
}
