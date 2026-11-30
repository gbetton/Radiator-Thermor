package com.thermor.radiator.feature.radiators.data

/** Sends commands to radiators and reports whether each one was carried out. */
interface RadiatorController {
    /** Turns the radiator on (heating at its setpoint) or off. */
    suspend fun setPower(
        radiatorId: String,
        on: Boolean,
    ): CommandResult

    /** Sets the radiator's target temperature, in °C. */
    suspend fun setSetpoint(
        radiatorId: String,
        celsius: Double,
    ): CommandResult
}

/** Outcome of a command. Success means the radiator confirmed it, not only that it was sent. */
sealed interface CommandResult {
    data object Success : CommandResult

    data class Failure(
        val error: CommandError,
    ) : CommandResult
}

/** Why a command did not succeed, grouped by what the user can do about it. */
enum class CommandError {
    /** The server could not be reached: the command was not sent. */
    NETWORK,

    /** The Overkiz session is no longer valid: the user must sign in again. */
    SESSION_EXPIRED,

    /** Overkiz failed or is under maintenance: the command was not sent. */
    SERVICE_UNAVAILABLE,

    /** The radiator or Overkiz could not carry out the command, for example because the radiator is unreachable. */
    REJECTED,

    /** The command was sent but its outcome is unknown: no confirmation arrived in time. */
    NO_CONFIRMATION,
}

/** Names of the Overkiz commands the app sends. */
object OverkizCommands {
    const val SET_OPERATING_MODE = "setOperatingMode"
    const val SET_TARGET_TEMPERATURE = "setTargetTemperature"

    /** Operating mode that heats at the setpoint ("manual" in the Thermor app). */
    const val MODE_ON = "basic"

    /** Operating mode of a radiator that is off. */
    const val MODE_OFF = "standby"
}
