package com.gbetton.radiator.core.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException

/**
 * Sends requests to the Atlantic account API on behalf of the app rather than of a user, for what a user
 * does before they can sign in: reset a password, create an account. Each request is authorized by an app
 * token (OAuth client credentials grant), as the Cozytouch app does. The token is kept for the next
 * requests, and renewed when the API says it has expired.
 */
class AtlanticAppClient(
    private val client: OkHttpClient,
    private val atlanticApiUrl: HttpUrl,
) {
    @Volatile
    private var appToken: String? = null

    /**
     * Sends the request to [path], relative to the Atlantic API, with the app token. [configure] adds the method,
     * body and headers. The caller closes the response.
     *
     * @throws IOException when the server cannot be reached.
     * @throws AppTokenException when the API refuses to give the app a token.
     */
    fun execute(
        path: String,
        configure: Request.Builder.() -> Request.Builder,
    ): Response {
        val response = send(path, configure)
        if (response.code != HttpStatus.UNAUTHORIZED) return response
        // The kept app token has expired: get a new one and try once more.
        response.close()
        appToken = null
        return send(path, configure)
    }

    private fun send(
        path: String,
        configure: Request.Builder.() -> Request.Builder,
    ): Response {
        val request =
            Request
                .Builder()
                .url(atlanticApiUrl.resolveOrThrow(path))
                .header("Authorization", "Bearer ${appToken()}")
                .configure()
                .build()
        return client.newCall(request).execute()
    }

    private fun appToken(): String = appToken ?: requestAppToken().also { appToken = it }

    private fun requestAppToken(): String {
        val request =
            Request
                .Builder()
                .url(atlanticApiUrl.resolveOrThrow("token"))
                .header("Authorization", "Basic $COZYTOUCH_CLIENT_CREDENTIALS")
                .post(FormBody.Builder().add("grant_type", "client_credentials").build())
                .build()
        return client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw AppTokenException()
            response.parseOrNull<TokenBody>()?.accessToken?.takeIf { it.isNotEmpty() } ?: throw AppTokenException()
        }
    }

    @Serializable
    private data class TokenBody(
        @SerialName("access_token") val accessToken: String? = null,
    )
}

/** The Atlantic API refused to give the app a token: the service is unavailable. */
class AppTokenException : Exception("No app token")
