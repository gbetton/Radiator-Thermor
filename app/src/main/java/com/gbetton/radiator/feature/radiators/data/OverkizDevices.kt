package com.gbetton.radiator.feature.radiators.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull

/** A device as returned by the Overkiz `setup/devices` endpoint. Only the fields the app uses are kept. */
@Serializable
data class OverkizDevice(
    val deviceURL: String,
    val label: String = "",
    val uiClass: String = "",
    /** Identifier of the place (room) the device is assigned to. */
    val placeOID: String? = null,
    /** False when Overkiz cannot reach the device. */
    val available: Boolean = true,
    val states: List<OverkizState> = emptyList(),
    val definition: OverkizDefinition = OverkizDefinition(),
)

/** What a device type supports. Only the commands are kept. */
@Serializable
data class OverkizDefinition(
    val commands: List<OverkizCommandDefinition> = emptyList(),
)

@Serializable
data class OverkizCommandDefinition(
    val commandName: String,
)

/**
 * A place as returned by the Overkiz `setup/places` endpoint: the home is the root place, and its
 * sub-places are the rooms (possibly grouped, for example by floor).
 */
@Serializable
data class OverkizPlace(
    val oid: String,
    val label: String = "",
    val subPlaces: List<OverkizPlace> = emptyList(),
)

/** A device state. Its value can be a number, a string or a structure, depending on the state. */
@Serializable
data class OverkizState(
    val name: String,
    val value: JsonElement? = null,
)

/**
 * Turns the Overkiz devices of an account into radiators, in the order Overkiz lists them: screens sort
 * them with [inDisplayOrder].
 *
 * Thermor and Atlantic radiators are `HeatingSystem` devices. Many of them report the measured
 * temperature through a separate sensor device that shares the radiator's base URL
 * (`io://<gateway>/<id>#1` for the radiator, `io://<gateway>/<id>#2` for its sensor).
 *
 * [home] is the root place: a radiator assigned to one of its sub-places gets that room's name.
 * A radiator assigned to the home itself, or read without [home], has no room.
 */
fun List<OverkizDevice>.toRadiators(home: OverkizPlace? = null): List<Radiator> {
    val roomsById =
        home
            ?.subPlaces
            .orEmpty()
            .flatMap { it.withSubPlaces() }
            .associate { it.oid to it.label }
    val temperaturesByBaseUrl =
        filter { it.uiClass == UI_CLASS_TEMPERATURE_SENSOR }
            .mapNotNull { sensor -> sensor.number(STATE_TEMPERATURE)?.let { baseUrl(sensor.deviceURL) to it } }
            .toMap()
    return filter { it.uiClass == UI_CLASS_HEATING_SYSTEM }
        .map { device ->
            val offline = device.isOffline()
            Radiator(
                id = device.deviceURL,
                name = device.label.ifBlank { device.deviceURL },
                // The last temperature of an unreachable radiator can be weeks old, so it is not shown.
                measuredTemperature =
                    if (offline) {
                        null
                    } else {
                        device.number(STATE_TEMPERATURE) ?: temperaturesByBaseUrl[baseUrl(device.deviceURL)]
                    },
                operatingState = if (offline) OperatingState.OFFLINE else device.operatingState(),
                setpoint = device.number(STATE_TARGET_TEMPERATURE) ?: device.number(STATE_COMFORT_TEMPERATURE),
                room = roomsById[device.placeOID]?.takeIf { it.isNotBlank() },
                canSwitchPower = device.accepts(OverkizCommands.SET_OPERATING_MODE),
                setpointRange =
                    if (device.accepts(OverkizCommands.SET_TARGET_TEMPERATURE)) {
                        MIN_SETPOINT..(device.number(STATE_MAXIMUM_TARGET_TEMPERATURE) ?: DEFAULT_MAX_SETPOINT)
                    } else {
                        null
                    },
            )
        }
}

/** This place and all the places inside it, at any depth. */
fun OverkizPlace.withSubPlaces(): List<OverkizPlace> = listOf(this) + subPlaces.flatMap { it.withSubPlaces() }

/**
 * Whether the radiator is switched on. The operating mode tells it ("standby" is off, any other mode such as
 * "basic" or "internal" is on), then the target heating level. The on/off state comes last: on Thermor radiators
 * it follows the heating element, which stops and starts by itself as the room nears the setpoint, so a radiator
 * that is on would flip between on and off.
 */
private fun OverkizDevice.operatingState(): OperatingState {
    val mode = text(STATE_OPERATING_MODE) ?: text(STATE_TARGET_HEATING_LEVEL)
    val onOff = text(STATE_ON_OFF)
    return when {
        mode != null -> if (mode in OFF_MODES) OperatingState.OFF else OperatingState.ON
        onOff != null -> if (onOff == "on") OperatingState.ON else OperatingState.OFF
        else -> OperatingState.UNKNOWN
    }
}

/** Overkiz marks a device it cannot reach as not available, with the status state "unavailable". */
private fun OverkizDevice.isOffline(): Boolean = !available || text(STATE_STATUS) == STATUS_UNAVAILABLE

private fun baseUrl(deviceUrl: String): String = deviceUrl.substringBefore('#')

private fun OverkizDevice.accepts(command: String): Boolean = definition.commands.any { it.commandName == command }

private fun OverkizDevice.primitive(name: String): JsonPrimitive? =
    states.firstOrNull { it.name == name }?.value as? JsonPrimitive

private fun OverkizDevice.number(name: String): Double? = primitive(name)?.doubleOrNull

private fun OverkizDevice.text(name: String): String? = primitive(name)?.contentOrNull?.lowercase()

internal const val UI_CLASS_HEATING_SYSTEM = "HeatingSystem"
private const val UI_CLASS_TEMPERATURE_SENSOR = "TemperatureSensor"

private const val STATE_TEMPERATURE = "core:TemperatureState"
private const val STATE_TARGET_TEMPERATURE = "core:TargetTemperatureState"
private const val STATE_COMFORT_TEMPERATURE = "core:ComfortRoomTemperatureState"
private const val STATE_ON_OFF = "core:OnOffState"
private const val STATE_OPERATING_MODE = "core:OperatingModeState"
private const val STATE_TARGET_HEATING_LEVEL = "io:TargetHeatingLevelState"
private const val STATE_MAXIMUM_TARGET_TEMPERATURE = "core:MaximumTargetTemperatureState"
private const val STATE_STATUS = "core:StatusState"
private const val STATUS_UNAVAILABLE = "unavailable"

/** Thermor radiators do not report a minimum setpoint; 7 °C is the lowest their own controls allow. */
private const val MIN_SETPOINT = 7.0

/** Used when a radiator does not report its maximum setpoint. */
private const val DEFAULT_MAX_SETPOINT = 28.0

private val OFF_MODES = setOf("off", "standby")
