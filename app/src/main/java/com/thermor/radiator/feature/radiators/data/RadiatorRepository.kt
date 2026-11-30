package com.thermor.radiator.feature.radiators.data

/** Reads the radiators of the signed-in account. */
interface RadiatorRepository {
    /** Fetches the current list of radiators with their latest known states. */
    suspend fun radiators(): RadiatorsResult
}

/** A radiator as shown to the user. */
data class Radiator(
    /** Overkiz device URL, unique per radiator. */
    val id: String,
    val name: String,
    /** Measured room temperature in °C, or null when the radiator does not report one. */
    val measuredTemperature: Double?,
    val operatingState: OperatingState,
    /** Setpoint temperature in °C, or null when the radiator does not report one. */
    val setpoint: Double?,
    /** Name of the room the radiator is in, or null when it is not assigned to a room. */
    val room: String? = null,
    /** Whether the app can turn the radiator on and off. */
    val canSwitchPower: Boolean = false,
    /** Setpoints the radiator accepts, in °C, or null when the app cannot change its setpoint. */
    val setpointRange: ClosedFloatingPointRange<Double>? = null,
) {
    /** What the user sees first: the room, or the device name when the radiator has no room. */
    val title: String get() = room ?: name
}

/** Whether a radiator is heating. UNKNOWN when it reports none of the states that tell. */
enum class OperatingState {
    ON,
    OFF,
    UNKNOWN,

    /** Overkiz cannot reach the radiator: its real state is unknown and it cannot take commands. */
    OFFLINE,
}

/** Outcome of reading the radiators. */
sealed interface RadiatorsResult {
    data class Success(
        val radiators: List<Radiator>,
    ) : RadiatorsResult

    data class Failure(
        val error: RadiatorsError,
    ) : RadiatorsResult
}

/** Why the radiators could not be read, grouped by what the user can do about it. */
enum class RadiatorsError {
    /** The server could not be reached: the user should check their connection. */
    NETWORK,

    /** The Overkiz session is no longer valid: the user must sign in again. */
    SESSION_EXPIRED,

    /** Overkiz failed or is under maintenance: the user should try again later. */
    SERVICE_UNAVAILABLE,
}
