package com.gbetton.radiator.feature.radiators.data

import com.gbetton.radiator.core.network.HttpStatus
import com.gbetton.radiator.core.network.OVERKIZ_API_URL
import com.gbetton.radiator.core.network.parseOrNull
import com.gbetton.radiator.core.network.resolveOrThrow
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

/**
 * Reads the radiators from the Overkiz `setup/devices` endpoint, and their rooms from `setup/places`,
 * with the session opened at login.
 * [client] must be the one used to log in, so its cookie jar holds the session cookie.
 */
class OverkizRadiatorRepository(
    private val client: OkHttpClient,
    private val overkizApiUrl: HttpUrl = OVERKIZ_API_URL.toHttpUrl(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : RadiatorRepository {
    override suspend fun radiators(): RadiatorsResult =
        withContext(ioDispatcher) {
            // The rooms are read at the same time as the devices, so a refresh waits for a single round trip.
            val home = async { home() }
            try {
                get("setup/devices").use { response ->
                    val devices = if (response.isSuccessful) response.parseOrNull<List<OverkizDevice>>() else null
                    when {
                        response.code == HttpStatus.UNAUTHORIZED -> {
                            RadiatorsResult.Failure(
                                RadiatorsError.SESSION_EXPIRED,
                            )
                        }

                        devices == null -> {
                            RadiatorsResult.Failure(RadiatorsError.SERVICE_UNAVAILABLE)
                        }

                        else -> {
                            RadiatorsResult.Success(devices.toRadiators(home.await()))
                        }
                    }
                }
            } catch (_: IOException) {
                RadiatorsResult.Failure(RadiatorsError.NETWORK)
            }
        }

    /**
     * Reads the home and its rooms, used to show the room of each radiator. Rooms are a convenience:
     * if they cannot be read, the radiators are still shown, with their device names.
     */
    private fun home(): OverkizPlace? =
        try {
            get("setup/places").use { response ->
                if (response.isSuccessful) response.parseOrNull<OverkizPlace>() else null
            }
        } catch (_: IOException) {
            null
        }

    private fun get(path: String) =
        client.newCall(Request.Builder().url(overkizApiUrl.resolveOrThrow(path)).build()).execute()
}
