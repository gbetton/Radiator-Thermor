package com.thermor.radiator.feature.passwordreset.data

import com.thermor.radiator.core.network.ATLANTIC_API_URL
import com.thermor.radiator.core.network.COZYTOUCH_CLIENT_CREDENTIALS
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
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.Locale

/**
 * Resets a Cozytouch password through the Atlantic API, as the Cozytouch app does. This API is not
 * documented: the requests below were read from the Cozytouch app (version 3.35.0). Each call is
 * authorized by an app token (OAuth client credentials grant), since the user cannot sign in.
 */
class AtlanticPasswordResetRepository(
    private val client: OkHttpClient,
    private val atlanticApiUrl: HttpUrl = ATLANTIC_API_URL.toHttpUrl(),
    private val language: () -> String = { Locale.getDefault().language },
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : PasswordResetRepository {
    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun requestCode(email: String): PasswordResetResult<Unit> =
        call("reset-password", OPERATION_RESET_PASSWORD, json.encodeToString(UserIdBody(email, language()))) {}

    override suspend fun validateCode(
        email: String,
        code: String,
    ): PasswordResetResult<ResetToken> =
        call("validate-code", OPERATION_VALIDATE_CODE, json.encodeToString(ValidateCodeBody(email, code))) {
            val body = it.parse<ResetTokenBody>()
            val token = body?.token
            val uuid = body?.uuid
            if (token.isNullOrEmpty() ||
                uuid.isNullOrEmpty()
            ) {
                throw ResetException(PasswordResetError.SERVICE_UNAVAILABLE)
            }
            ResetToken(token, uuid)
        }

    override suspend fun updatePassword(
        token: ResetToken,
        password: String,
    ): PasswordResetResult<Unit> =
        call(
            "update-password",
            OPERATION_UPDATE_PASSWORD,
            json.encodeToString(UpdatePasswordBody(token.token, token.uuid, password)),
        ) {}

    /** Posts [body] to the account endpoint [path] and reads a successful response with [onSuccess]. */
    private suspend fun <T> call(
        path: String,
        operationId: String,
        body: String,
        onSuccess: (Response) -> T,
    ): PasswordResetResult<T> =
        withContext(ioDispatcher) {
            try {
                val request =
                    Request
                        .Builder()
                        .url(atlanticApiUrl.resolveOrThrow("$ACCOUNTS_PATH$path"))
                        .header("Authorization", "Bearer ${requestAppToken()}")
                        .header("X-Operation-ID", operationId)
                        .post(body.toRequestBody(JSON_MEDIA_TYPE))
                        .build()
                client.newCall(request).execute().use { response ->
                    failOnError(response)
                    PasswordResetResult.Success(onSuccess(response))
                }
            } catch (e: ResetException) {
                PasswordResetResult.Failure(e.error)
            } catch (_: IOException) {
                PasswordResetResult.Failure(PasswordResetError.NETWORK)
            }
        }

    private fun requestAppToken(): String {
        val request =
            Request
                .Builder()
                .url(atlanticApiUrl.resolveOrThrow("token"))
                .header("Authorization", "Basic $COZYTOUCH_CLIENT_CREDENTIALS")
                .post(FormBody.Builder().add("grant_type", "client_credentials").build())
                .build()
        return client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw ResetException(PasswordResetError.SERVICE_UNAVAILABLE)
            response.parse<TokenBody>()?.accessToken?.takeIf { it.isNotEmpty() }
                ?: throw ResetException(PasswordResetError.SERVICE_UNAVAILABLE)
        }
    }

    private fun failOnError(response: Response) {
        if (response.isSuccessful) return
        val transient = response.code == HTTP_TOO_MANY_REQUESTS || response.code >= HTTP_SERVER_ERROR
        throw ResetException(if (transient) PasswordResetError.SERVICE_UNAVAILABLE else PasswordResetError.REJECTED)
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

    private class ResetException(
        val error: PasswordResetError,
    ) : Exception(error.name)

    @Serializable
    private data class TokenBody(
        @SerialName("access_token") val accessToken: String? = null,
    )

    @Serializable
    private data class UserIdBody(
        val userId: String,
        val locale: String,
    )

    @Serializable
    private data class ValidateCodeBody(
        val userId: String,
        val code: String,
    )

    @Serializable
    private data class ResetTokenBody(
        val token: String? = null,
        val uuid: String? = null,
    )

    @Serializable
    private data class UpdatePasswordBody(
        val token: String,
        val uuid: String,
        val password: String,
    )

    private companion object {
        const val ACCOUNTS_PATH = "magellan/accounts/"
        const val OPERATION_RESET_PASSWORD = "GacomaWcfService.PasswordService.ResetPassword"
        const val OPERATION_VALIDATE_CODE = "GacomaWcfService.PasswordService.ValidateCode"
        const val OPERATION_UPDATE_PASSWORD = "GacomaWcfService.PasswordService.UpdatePassword"
        val JSON_MEDIA_TYPE = "application/json".toMediaType()
        const val HTTP_TOO_MANY_REQUESTS = 429
        const val HTTP_SERVER_ERROR = 500
    }
}
