package com.thermor.radiator.feature.login.data

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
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
 * This is the flow used by the Cozytouch app, as documented by the pyoverkiz library.
 */
class OverkizLoginRepository(
    private val client: OkHttpClient,
    private val atlanticApiUrl: HttpUrl = ATLANTIC_API_URL.toHttpUrl(),
    private val overkizApiUrl: HttpUrl = OVERKIZ_API_URL.toHttpUrl(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : LoginRepository {
    override suspend fun login(credentials: Credentials): LoginResult =
        withContext(ioDispatcher) {
            try {
                val accessToken = requestAccessToken(credentials)
                val jwt = requestJwt(accessToken)
                openOverkizSession(jwt)
                LoginResult.Success
            } catch (e: LoginException) {
                LoginResult.Failure(e.error)
            } catch (_: IOException) {
                LoginResult.Failure(LoginError.NETWORK)
            }
        }

    private fun requestAccessToken(credentials: Credentials): String {
        val form =
            FormBody
                .Builder()
                .add("grant_type", "password")
                .add("username", ATLANTIC_USERNAME_PREFIX + credentials.username)
                .add("password", credentials.password)
                .build()
        val request =
            Request
                .Builder()
                .url(atlanticApiUrl.resolveOrThrow("token"))
                .header("Authorization", "Basic $COZYTOUCH_CLIENT_CREDENTIALS")
                .post(form)
                .build()
        return client.newCall(request).execute().use { response ->
            failOnTransientError(response)
            val token = response.parse<TokenResponse>()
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
                HTTP_OK -> {
                    if (response.parse<OverkizLoginResponse>()?.success != true) {
                        throw LoginException(LoginError.INVALID_CREDENTIALS)
                    }
                }

                HTTP_NO_CONTENT -> {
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
            response.code == HTTP_TOO_MANY_REQUESTS -> throw LoginException(LoginError.TOO_MANY_REQUESTS)
            response.code >= HTTP_SERVER_ERROR -> throw LoginException(LoginError.SERVICE_UNAVAILABLE)
        }
    }

    /** Overkiz reports rate limiting and maintenance in the error message of a 4xx response. */
    private fun overkizError(response: Response): LoginError {
        val message = response.parse<OverkizErrorResponse>()?.error.orEmpty()
        return when {
            message.contains("too many", ignoreCase = true) -> LoginError.TOO_MANY_REQUESTS
            message.contains("maintenance", ignoreCase = true) -> LoginError.SERVICE_UNAVAILABLE
            else -> LoginError.INVALID_CREDENTIALS
        }
    }

    private inline fun <reified T> Response.parse(): T? =
        try {
            json.decodeFromString<T>(body.string())
        } catch (_: SerializationException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }

    private fun HttpUrl.resolveOrThrow(path: String): HttpUrl =
        requireNotNull(resolve(path)) { "Cannot resolve $path against $this" }

    private class LoginException(
        val error: LoginError,
    ) : Exception(error.name)

    @Serializable
    private data class TokenResponse(
        @SerialName("access_token") val accessToken: String? = null,
        val error: String? = null,
    )

    @Serializable
    private data class OverkizLoginResponse(
        val success: Boolean = false,
    )

    @Serializable
    private data class OverkizErrorResponse(
        val error: String? = null,
    )

    companion object {
        const val ATLANTIC_API_URL = "https://apis.groupe-atlantic.com/"
        const val OVERKIZ_API_URL = "https://ha110-1.overkiz.com/enduser-mobile-web/enduserAPI/"

        /**
         * OAuth client credentials of the Cozytouch app, already Base64-encoded. They identify the app,
         * not the user: they ship in every copy of the Cozytouch app and in open source clients such as
         * pyoverkiz, so they are not a secret.
         */
        private const val COZYTOUCH_CLIENT_CREDENTIALS =
            "Q3RfMUpWeVRtSUxYOEllZkE3YVVOQmpGblpVYToyRWNORHpfZHkzNDJVSnFvMlo3cFNKTnZVdjBh"

        /** Cozytouch accounts belong to this Atlantic user directory. */
        private const val ATLANTIC_USERNAME_PREFIX = "GA-PRIVATEPERSON/"
        private const val INVALID_GRANT = "invalid_grant"

        private const val HTTP_OK = 200
        private const val HTTP_NO_CONTENT = 204
        private const val HTTP_TOO_MANY_REQUESTS = 429
        private const val HTTP_SERVER_ERROR = 500

        private val json = Json { ignoreUnknownKeys = true }
    }
}
