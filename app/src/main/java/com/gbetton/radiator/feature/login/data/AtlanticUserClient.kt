package com.gbetton.radiator.feature.login.data

import com.gbetton.radiator.core.network.AtlanticTokens
import com.gbetton.radiator.core.network.HttpStatus
import com.gbetton.radiator.core.network.isTransientError
import com.gbetton.radiator.core.network.parseOrNull
import com.gbetton.radiator.core.network.resolveOrThrow
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException

/**
 * Sends requests to the Atlantic API (under `magellan/`) as the signed-in user, with the Atlantic token kept
 * at login in [tokenStore]. When that token has expired, a new one is asked for with the remembered
 * credentials, if any.
 */
class AtlanticUserClient(
    private val client: OkHttpClient,
    private val tokenStore: AtlanticTokenStore,
    private val credentialStore: CredentialStore,
    private val atlanticApiUrl: HttpUrl,
) {
    /**
     * Sends the request to [path], relative to `magellan/`, with [operationId] as its `X-Operation-ID`.
     * [method] sets the method and body. The token is renewed once if the API says it has expired. The caller
     * closes the response.
     *
     * @throws IOException when the server cannot be reached.
     * @throws AtlanticSessionExpiredException when the token has expired and cannot be renewed.
     * @throws AtlanticUnavailableException when the API fails while renewing the token.
     */
    fun send(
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
        val credentials = credentialStore.load() ?: throw AtlanticSessionExpiredException()
        val token = userToken(credentials) ?: throw AtlanticSessionExpiredException()
        tokenStore.token = token
        return token
    }

    /** The Atlantic token of [credentials], or null if the API refuses them. */
    private fun userToken(credentials: Credentials): String? {
        val grant = AtlanticTokens.passwordGrant(credentials.username, credentials.password)
        return client.newCall(AtlanticTokens.request(atlanticApiUrl, grant)).execute().use { response ->
            if (response.isTransientError) throw AtlanticUnavailableException()
            response.parseOrNull<AtlanticTokens.Response>()?.accessToken?.takeIf { it.isNotEmpty() }
        }
    }

    private companion object {
        const val MAGELLAN_PATH = "magellan/"
    }
}

/** The Atlantic session has expired and no remembered credentials can renew it: the user signs in again. */
class AtlanticSessionExpiredException : Exception("Atlantic session expired")

/** The Atlantic API failed while renewing the user's token. */
class AtlanticUnavailableException : Exception("Atlantic API unavailable")

/** The failures any Atlantic call made as the user can end with, whatever the feature. */
enum class AtlanticUserFailure {
    /** The server could not be reached. */
    NETWORK,

    /** The API failed while renewing the token. */
    SERVICE_UNAVAILABLE,

    /** The session has expired and cannot be renewed. */
    SESSION_EXPIRED,
}

/** Runs [block], handing the failures common to the Atlantic calls made as the user to [onFailure]. */
inline fun <T> catchAtlanticUserFailures(
    onFailure: (AtlanticUserFailure) -> T,
    block: () -> T,
): T =
    try {
        block()
    } catch (_: AtlanticSessionExpiredException) {
        onFailure(AtlanticUserFailure.SESSION_EXPIRED)
    } catch (_: AtlanticUnavailableException) {
        onFailure(AtlanticUserFailure.SERVICE_UNAVAILABLE)
    } catch (_: IOException) {
        onFailure(AtlanticUserFailure.NETWORK)
    }
