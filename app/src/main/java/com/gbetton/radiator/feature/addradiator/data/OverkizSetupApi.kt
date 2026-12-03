package com.gbetton.radiator.feature.addradiator.data

import com.gbetton.radiator.core.network.parseOrNull
import com.gbetton.radiator.feature.radiators.data.OverkizDevice
import com.gbetton.radiator.feature.radiators.data.OverkizPlace
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** The account's setup, as the pairing reads and changes it: bridges, devices and rooms. */
internal class OverkizSetupApi(
    private val http: OverkizHttp,
) {
    fun gateways(): List<OverkizGateway> =
        http.send(http.get("setup/gateways")) { it.parseOrNull<List<OverkizGateway>>() }

    fun devices(): List<OverkizDevice> = http.send(http.get("setup/devices")) { it.parseOrNull<List<OverkizDevice>>() }

    /** The root place of the account, with its rooms. */
    fun home(): OverkizPlace = http.send(http.get("setup/places")) { it.parseOrNull<OverkizPlace>() }

    /** Creates a room named [name] in [parentOid], and returns its id when Overkiz tells it. */
    fun createRoom(
        parentOid: String,
        name: String,
    ): String? {
        val body =
            buildJsonObject {
                put("label", name)
                put("type", ROOM_TYPE_OTHER)
            }.toString()
        return http.sendOrNull(http.post("setup/places/$parentOid/subPlaces", body)) {
            it.parseOrNull<PlaceResponse>()?.oid
        }
    }

    /** Deletes the room [oid], for example one created for a radiator that could not be added. */
    fun deleteRoom(oid: String) {
        http.sendOrNull(http.delete("setup/places/$oid")) { }
    }

    /** Puts the device in the room [placeOid]. */
    fun relocate(
        deviceUrl: String,
        placeOid: String,
    ) {
        http.sendOrNull(http.put("setup/devices", deviceUrl, "relocate", placeOid)) { }
    }

    @Serializable
    data class OverkizGateway(
        val gatewayId: String,
    )

    @Serializable
    private data class PlaceResponse(
        val oid: String? = null,
    )

    private companion object {
        /** Overkiz place type "Other", which the Cozytouch app uses for a room of any kind. */
        const val ROOM_TYPE_OTHER = 29
    }
}
