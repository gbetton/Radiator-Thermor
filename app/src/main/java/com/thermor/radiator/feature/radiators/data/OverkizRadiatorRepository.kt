package com.thermor.radiator.feature.radiators.data

import com.thermor.radiator.core.network.OVERKIZ_API_URL
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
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
            val url = requireNotNull(overkizApiUrl.resolve("setup/devices")) { "Invalid Overkiz URL" }
            try {
                val home = home()
                client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                    when {
                        response.code == HTTP_UNAUTHORIZED -> {
                            RadiatorsResult.Failure(RadiatorsError.SESSION_EXPIRED)
                        }

                        !response.isSuccessful -> {
                            RadiatorsResult.Failure(RadiatorsError.SERVICE_UNAVAILABLE)
                        }

                        else -> {
                            val devices = json.decodeFromString<List<OverkizDevice>>(response.body.string())
                            RadiatorsResult.Success(devices.toRadiators(home))
                        }
                    }
                }
            } catch (_: IOException) {
                RadiatorsResult.Failure(RadiatorsError.NETWORK)
            } catch (_: SerializationException) {
                RadiatorsResult.Failure(RadiatorsError.SERVICE_UNAVAILABLE)
            } catch (_: IllegalArgumentException) {
                RadiatorsResult.Failure(RadiatorsError.SERVICE_UNAVAILABLE)
            }
        }

    /**
     * Reads the home and its rooms, used to show the room of each radiator. Rooms are a convenience:
     * if they cannot be read, the radiators are still shown, with their device names.
     */
    private fun home(): OverkizPlace? {
        val url = requireNotNull(overkizApiUrl.resolve("setup/places")) { "Invalid Overkiz URL" }
        return client.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (!response.isSuccessful) return@use null
            try {
                json.decodeFromString<OverkizPlace>(response.body.string())
            } catch (_: SerializationException) {
                null
            } catch (_: IllegalArgumentException) {
                null
            }
        }
    }

    companion object {
        private const val HTTP_UNAUTHORIZED = 401

        private val json = Json { ignoreUnknownKeys = true }
    }
}
