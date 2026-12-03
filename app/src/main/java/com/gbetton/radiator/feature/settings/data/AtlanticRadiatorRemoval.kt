package com.gbetton.radiator.feature.settings.data

import com.gbetton.radiator.core.network.ATLANTIC_API_URL
import com.gbetton.radiator.core.network.HttpStatus
import com.gbetton.radiator.core.network.isTransientError
import com.gbetton.radiator.core.network.parseOrNull
import com.gbetton.radiator.feature.login.data.AtlanticTokenStore
import com.gbetton.radiator.feature.login.data.AtlanticUserClient
import com.gbetton.radiator.feature.login.data.AtlanticUserFailure
import com.gbetton.radiator.feature.login.data.CredentialStore
import com.gbetton.radiator.feature.login.data.catchAtlanticUserFailures
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Response

/**
 * Removes a radiator from the Cozytouch account through the Atlantic API, as the Cozytouch app does. This API
 * is not documented: the requests below were read from the Cozytouch app (version 3.35.0). Like that app, it
 * finds the Atlantic device of the radiator among the devices of the account's bridges, deletes the devices it
 * controls (its temperature sensor) then the radiator itself, and deletes its zone if it is left empty.
 *
 * The calls are made as the user, through [AtlanticUserClient].
 */
class AtlanticRadiatorRemoval(
    client: OkHttpClient,
    tokenStore: AtlanticTokenStore,
    credentialStore: CredentialStore,
    atlanticApiUrl: HttpUrl = ATLANTIC_API_URL.toHttpUrl(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : RadiatorRemoval {
    private val userClient = AtlanticUserClient(client, tokenStore, credentialStore, atlanticApiUrl)

    override suspend fun remove(radiatorId: String): RemovalResult =
        withContext(ioDispatcher) {
            catchAtlanticUserFailures(onFailure = { RemovalResult.Failure(it.toRemovalError()) }) {
                try {
                    val gateways = get<List<GatewayBody>>("gateways/", OPERATION_GATEWAYS)
                    val (gateway, devices, device) = find(gateways, radiatorId)
                    // The devices it controls go first: if one fails, the radiator is still there to remove again.
                    devices.filter { it.masterDeviceId == device.deviceId }.forEach {
                        delete("cozytouch/devices/${it.deviceId}", OPERATION_DELETE_DEVICE)
                    }
                    delete("cozytouch/devices/${device.deviceId}", OPERATION_DELETE_DEVICE)
                    deleteZoneIfEmpty(gateway, device)
                    RemovalResult.Success
                } catch (e: RemovalException) {
                    RemovalResult.Failure(e.error)
                }
            }
        }

    /** The bridge, its devices and the Atlantic device of the radiator whose Overkiz device URL is [radiatorId]. */
    private fun find(
        gateways: List<GatewayBody>,
        radiatorId: String,
    ): Triple<GatewayBody, List<DeviceBody>, DeviceBody> {
        gateways.forEach { gateway ->
            val devices = get<List<DeviceBody>>("devices/?gatewayId=${gateway.id}", OPERATION_DEVICES)
            val device =
                devices.firstOrNull { it.deviceUrl == radiatorId }
                    // Atlantic may list the device without the "#1" that Overkiz adds to the radiator's URL.
                    ?: devices.firstOrNull {
                        it.masterDeviceId == null &&
                            it.deviceUrl?.substringBefore('#') == radiatorId.substringBefore('#')
                    }
            if (device != null) return Triple(gateway, devices, device)
        }
        throw RemovalException(RemovalError.NOT_FOUND)
    }

    /** Deletes the zone of [device] if no device is left in it. A failure here does not undo the removal. */
    private fun deleteZoneIfEmpty(
        gateway: GatewayBody,
        device: DeviceBody,
    ) {
        val zoneId = device.zoneId ?: return
        val setupId = gateway.setupId ?: return
        // The radiator is removed: whatever fails here, an empty zone left behind only shows in the Cozytouch app.
        catchAtlanticUserFailures(onFailure = {}) {
            try {
                val zone =
                    get<List<ZoneBody>>(
                        "zones/?setupId=$setupId",
                        OPERATION_ZONES,
                    ).firstOrNull { it.id == zoneId }
                if (zone != null && zone.numberOfDevices == 0) delete("zones/$zoneId", OPERATION_DELETE_ZONE)
            } catch (_: RemovalException) {
                // See above.
            }
        }
    }

    private inline fun <reified T> get(
        path: String,
        operationId: String,
    ): T =
        userClient.send(path, operationId) { get() }.use { response ->
            failOnError(response)
            response.parseOrNull<T>() ?: throw RemovalException(RemovalError.SERVICE_UNAVAILABLE)
        }

    private fun delete(
        path: String,
        operationId: String,
    ) {
        userClient.send(path, operationId) { delete() }.use(::failOnError)
    }

    private fun failOnError(response: Response) {
        if (response.isSuccessful) return
        throw RemovalException(
            when {
                response.isTransientError -> RemovalError.SERVICE_UNAVAILABLE
                response.code == HttpStatus.UNAUTHORIZED -> RemovalError.SESSION_EXPIRED
                else -> RemovalError.REJECTED
            },
        )
    }

    private fun AtlanticUserFailure.toRemovalError(): RemovalError =
        when (this) {
            AtlanticUserFailure.NETWORK -> RemovalError.NETWORK
            AtlanticUserFailure.SERVICE_UNAVAILABLE -> RemovalError.SERVICE_UNAVAILABLE
            AtlanticUserFailure.SESSION_EXPIRED -> RemovalError.SESSION_EXPIRED
        }

    private class RemovalException(
        val error: RemovalError,
    ) : Exception(error.name)

    @Serializable
    private data class GatewayBody(
        val id: Int,
        val setupId: Int? = null,
    )

    @Serializable
    private data class DeviceBody(
        val deviceId: Int,
        val deviceUrl: String? = null,
        val masterDeviceId: Int? = null,
        val zoneId: Int? = null,
    )

    @Serializable
    private data class ZoneBody(
        val id: Int,
        val numberOfDevices: Int = 0,
    )

    private companion object {
        const val OPERATION_GATEWAYS = "GacomaWcfService.GatewayService.GetGateways"
        const val OPERATION_DEVICES = "GacomaWcfService.DeviceService.GetAllLinkedToGatewayId"
        const val OPERATION_DELETE_DEVICE = "GacomaWcfService.DeviceService.DeleteDevice"
        const val OPERATION_ZONES = "GacomaWcfService.ZoneService.GetZoneFromSetup"
        const val OPERATION_DELETE_ZONE = "GacomaWcfService.ZoneService.DeleteZone"
    }
}
