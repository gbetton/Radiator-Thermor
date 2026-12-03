package com.gbetton.radiator.feature.login.data

import com.gbetton.radiator.core.network.ATLANTIC_API_URL
import com.gbetton.radiator.core.network.AtlanticTokens
import com.gbetton.radiator.core.network.HttpStatus
import com.gbetton.radiator.core.network.OVERKIZ_API_URL
import com.gbetton.radiator.core.network.parseOrNull
import com.gbetton.radiator.core.network.resolveOrThrow
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException

/**
 * Logs in to Overkiz with a Cozytouch account, in three steps:
 * 1. exchange the username and password for an access token on the Atlantic API;
 * 2. exchange that token for a JWT;
 * 3. open an Overkiz session with the JWT. The session cookie is kept by [client]'s cookie jar.
 *
 * The access token of step 1 is kept in [tokenStore], for the Atlantic API calls made as the user.
 *
 * This is the flow used by the Cozytouch app, as documented by the pyoverkiz library.
 */
class OverkizLoginRepository(
    private val client: OkHttpClient,
    private val atlanticApiUrl: HttpUrl = ATLANTIC_API_URL.toHttpUrl(),
    private val overkizApiUrl: HttpUrl = OVERKIZ_API_URL.toHttpUrl(),
    private val tokenStore: AtlanticTokenStore = AtlanticTokenStore(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : LoginRepository {
    override suspend fun login(credentials: Credentials): LoginResult =
        withContext(ioDispatcher) {
            // A failed login must not leave the token of the previous account behind.
            tokenStore.clear()
            try {
                val accessToken = requestAccessToken(credentials)
                val jwt = requestJwt(accessToken)
                openOverkizSession(jwt)
                tokenStore.token = accessToken
                LoginResult.Success
            } catch (e: LoginException) {
                LoginResult.Failure(e.error)
            } catch (_: IOException) {
                LoginResult.Failure(LoginError.NETWORK)
            }
        }

    override fun logout() {
        tokenStore.clear()
    }

    private fun requestAccessToken(credentials: Credentials): String {
        val request =
            AtlanticTokens.request(
                atlanticApiUrl,
                AtlanticTokens.passwordGrant(credentials.username, credentials.password),
            )
        return client.newCall(request).execute().use { response ->
            failOnTransientError(response)
            val token = response.parseOrNull<AtlanticTokens.Response>()
            val accessToken = token?.accessToken
            when {
                token?.error == INVALID_GRANT -> throw LoginException(LoginError.INVALID_CREDENTIALS)
                accessToken.isNullOrEmpty() -> throw LoginException(LoginError.SERVICE_UNAVAILABLE)
                else -> accessToken
            }
        }
    }

    private fun requestJwt(accessToken: String): String {
        val request =
            Request
                .Builder()
                .url(atlanticApiUrl.resolveOrThrow("magellan/accounts/jwt"))
                .header("Authorization", "Bearer $accessToken")
                .build()
        return client.newCall(request).execute().use { response ->
            failOnTransientError(response)
            // The JWT comes back as a JSON string, wrapped in quotes.
            val jwt =
                response.body
                    .string()
                    .trim()
                    .trim('"')
            if (!response.isSuccessful || jwt.isEmpty()) throw LoginException(LoginError.SERVICE_UNAVAILABLE)
            jwt
        }
    }

    private fun openOverkizSession(jwt: String) {
        val request =
            Request
                .Builder()
                .url(overkizApiUrl.resolveOrThrow("login"))
                .post(FormBody.Builder().add("jwt", jwt).build())
                .build()
        client.newCall(request).execute().use { response ->
            when (response.code) {
                HttpStatus.OK -> {
                    if (response.parseOrNull<OverkizLoginResponse>()?.success != true) {
                        throw LoginException(LoginError.INVALID_CREDENTIALS)
                    }
                }

                HttpStatus.NO_CONTENT -> {
                    Unit
                }

                else -> {
                    failOnTransientError(response)
                    throw LoginException(overkizError(response))
                }
            }
        }
    }

    /** Throws for errors that are not about the credentials: rate limiting and server failures. */
    private fun failOnTransientError(response: Response) {
        when {
            response.code == HttpStatus.TOO_MANY_REQUESTS -> throw LoginException(LoginError.TOO_MANY_REQUESTS)
            response.code >= HttpStatus.SERVER_ERROR -> throw LoginException(LoginError.SERVICE_UNAVAILABLE)
        }
    }

    /** Overkiz reports rate limiting and maintenance in the error message of a 4xx response. */
    private fun overkizError(response: Response): LoginError {
        val message = response.parseOrNull<OverkizErrorResponse>()?.error.orEmpty()
        return when {
            message.contains("too many", ignoreCase = true) -> LoginError.TOO_MANY_REQUESTS
            message.contains("maintenance", ignoreCase = true) -> LoginError.SERVICE_UNAVAILABLE
            else -> LoginError.INVALID_CREDENTIALS
        }
    }

    private class LoginException(
        val error: LoginError,
    ) : Exception(error.name)

    @Serializable
    private data class OverkizLoginResponse(
        val success: Boolean = false,
    )

    @Serializable
    private data class OverkizErrorResponse(
        val error: String? = null,
    )

    companion object {
        private const val INVALID_GRANT = "invalid_grant"
    }
}
