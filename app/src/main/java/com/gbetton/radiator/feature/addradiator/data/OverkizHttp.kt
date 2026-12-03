package com.gbetton.radiator.feature.addradiator.data

import com.gbetton.radiator.core.network.HttpStatus
import com.gbetton.radiator.core.network.resolveOrThrow
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

/**
 * Sends the Overkiz requests of the pairing. Blocking: call it from an IO dispatcher. Throws
 * [PairingException] when Overkiz answers with an error, and IOException when it cannot be reached.
 */
internal class OverkizHttp(
    private val client: OkHttpClient,
    private val baseUrl: HttpUrl,
) {
    fun get(path: String): Request =
        Request
            .Builder()
            .url(baseUrl.resolveOrThrow(path))
            .get()
            .build()

    fun post(
        path: String,
        jsonBody: String = EMPTY_BODY,
    ): Request =
        Request
            .Builder()
            .url(baseUrl.resolveOrThrow(path))
            .post(jsonBody.toRequestBody(JSON_MEDIA_TYPE))
            .build()

    fun delete(path: String): Request =
        Request
            .Builder()
            .url(baseUrl.resolveOrThrow(path))
            .delete()
            .build()

    /** A PUT without body to `<base>/<path>/<segments>`, each segment encoded, for example a device URL. */
    fun put(
        path: String,
        vararg segments: String,
    ): Request {
        val url =
            baseUrl
                .resolveOrThrow(path)
                .newBuilder()
                .apply { segments.forEach { addPathSegment(it) } }
                .build()
        return Request
            .Builder()
            .url(url)
            .put(EMPTY_BODY.toRequestBody(JSON_MEDIA_TYPE))
            .build()
    }

    /** Runs [request] and parses its answer, which must be readable. */
    fun <T : Any> send(
        request: Request,
        parse: (Response) -> T?,
    ): T = sendOrNull(request, parse) ?: throw PairingException(PairingError.SERVICE_UNAVAILABLE)

    /** Runs [request] and parses its answer, or returns null when [parse] cannot read it. */
    fun <T : Any> sendOrNull(
        request: Request,
        parse: (Response) -> T?,
    ): T? =
        client.newCall(request).execute().use { response ->
            when {
                response.code == HttpStatus.UNAUTHORIZED -> throw PairingException(PairingError.SESSION_EXPIRED)
                !response.isSuccessful -> throw PairingException(PairingError.SERVICE_UNAVAILABLE)
                else -> parse(response)
            }
        }

    private companion object {
        const val EMPTY_BODY = ""
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}

/** An Overkiz call failed with [error]. */
internal class PairingException(
    val error: PairingError,
) : Exception(error.name)
