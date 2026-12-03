package com.gbetton.radiator.feature.settings.data

import com.gbetton.radiator.core.network.ATLANTIC_API_URL
import com.gbetton.radiator.core.network.AtlanticTokens
import com.gbetton.radiator.core.network.HttpStatus
import com.gbetton.radiator.core.network.isTransientError
import com.gbetton.radiator.core.network.parseOrNull
import com.gbetton.radiator.core.network.resolveOrThrow
import com.gbetton.radiator.feature.login.data.AtlanticTokenStore
import com.gbetton.radiator.feature.login.data.CredentialStore
import com.gbetton.radiator.feature.login.data.Credentials
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException

/**
 * Removes a radiator from the Cozytouch account through the Atlantic API, as the Cozytouch app does. This API
 * is not documented: the requests below were read from the Cozytouch app (version 3.35.0). Like that app, it
 * finds the Atlantic device of the radiator among the devices of the account's bridges, deletes the devices it
 * controls (its temperature sensor) then the radiator itself, and deletes its zone if it is left empty.
 *
 * The calls are made as the user, with the Atlantic token kept at login in [tokenStore]. When that token has
 * expired, a new one is asked for with the remembered credentials, if any.
 */
class AtlanticRadiatorRemoval(
    private val client: OkHttpClient,
    private val tokenStore: AtlanticTokenStore,
    private val credentialStore: CredentialStore,
    private val atlanticApiUrl: HttpUrl = ATLANTIC_API_URL.toHttpUrl(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : RadiatorRemoval {
    override suspend fun remove(radiatorId: String): RemovalResult =
        withContext(ioDispatcher) {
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
            } catch (_: IOException) {
                RemovalResult.Failure(RemovalError.NETWORK)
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
        try {
            val zone = get<List<ZoneBody>>("zones/?setupId=$setupId", OPERATION_ZONES).firstOrNull { it.id == zoneId }
            if (zone != null && zone.numberOfDevices == 0) delete("zones/$zoneId", OPERATION_DELETE_ZONE)
        } catch (_: RemovalException) {
            // The radiator is removed: an empty zone left behind only shows in the Cozytouch app.
        } catch (_: IOException) {
            // Same for a network failure at this point.
        }
    }

    private inline fun <reified T> get(
        path: String,
        operationId: String,
    ): T =
        send(path, operationId) { get() }.use { response ->
            failOnError(response)
            response.parseOrNull<T>() ?: throw RemovalException(RemovalError.SERVICE_UNAVAILABLE)
        }

    private fun delete(
        path: String,
        operationId: String,
    ) {
        send(path, operationId) { delete() }.use(::failOnError)
    }

    /** Sends the request as the user, renewing the Atlantic token once if the API says it has expired. */
    private fun send(
        path: String,
        operationId: String,
        method: Request.Builder.() -> Request.Builder,
    ): Response {
        val response = client.newCall(request(path, operationId, tokenStore.token ?: renewToken(), method)).execute()
        if (response.code != HttpStatus.UNAUTHORIZED) return response
        response.close()
        return client.newCall(request(path, operationId, renewToken(), method)).execute()
    }

    private fun request(
        path: String,
        operationId: String,
        token: String,
        method: Request.Builder.() -> Request.Builder,
    ): Request =
        Request
            .Builder()
            .url(atlanticApiUrl.resolveOrThrow("$MAGELLAN_PATH$path"))
            .header("Authorization", "Bearer $token")
            .header("X-Operation-ID", operationId)
            .method()
            .build()

    /** Signs in again on the Atlantic API with the remembered credentials, or reports the expired session. */
    private fun renewToken(): String {
        val credentials = credentialStore.load() ?: throw RemovalException(RemovalError.SESSION_EXPIRED)
        val token = userToken(credentials) ?: throw RemovalException(RemovalError.SESSION_EXPIRED)
        tokenStore.token = token
        return token
    }

    /** The Atlantic token of [credentials], or null if the API refuses them. */
    private fun userToken(credentials: Credentials): String? {
        val grant = AtlanticTokens.passwordGrant(credentials.username, credentials.password)
        return client.newCall(AtlanticTokens.request(atlanticApiUrl, grant)).execute().use { response ->
            if (response.isTransientError) throw RemovalException(RemovalError.SERVICE_UNAVAILABLE)
            response.parseOrNull<AtlanticTokens.Response>()?.accessToken?.takeIf { it.isNotEmpty() }
        }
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
        const val MAGELLAN_PATH = "magellan/"
        const val OPERATION_GATEWAYS = "GacomaWcfService.GatewayService.GetGateways"
        const val OPERATION_DEVICES = "GacomaWcfService.DeviceService.GetAllLinkedToGatewayId"
        const val OPERATION_DELETE_DEVICE = "GacomaWcfService.DeviceService.DeleteDevice"
        const val OPERATION_ZONES = "GacomaWcfService.ZoneService.GetZoneFromSetup"
        const val OPERATION_DELETE_ZONE = "GacomaWcfService.ZoneService.DeleteZone"
    }
}
