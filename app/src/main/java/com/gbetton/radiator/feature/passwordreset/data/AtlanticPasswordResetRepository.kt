package com.gbetton.radiator.feature.passwordreset.data

import com.gbetton.radiator.core.network.ATLANTIC_API_URL
import com.gbetton.radiator.core.network.ApiJson
import com.gbetton.radiator.core.network.COZYTOUCH_CLIENT_CREDENTIALS
import com.gbetton.radiator.core.network.HttpStatus
import com.gbetton.radiator.core.network.parseOrNull
import com.gbetton.radiator.core.network.resolveOrThrow
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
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
 * authorized by an app token (OAuth client credentials grant), since the user cannot sign in. The token
 * is kept for the next steps of the reset, and renewed when the API says it has expired.
 */
class AtlanticPasswordResetRepository(
    private val client: OkHttpClient,
    private val atlanticApiUrl: HttpUrl = ATLANTIC_API_URL.toHttpUrl(),
    private val language: () -> String = { Locale.getDefault().language },
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : PasswordResetRepository {
    @Volatile
    private var appToken: String? = null

    override suspend fun requestCode(email: String): PasswordResetResult<Unit> =
        call("reset-password", OPERATION_RESET_PASSWORD, ApiJson.encodeToString(UserIdBody(email, language()))) {}

    override suspend fun validateCode(
        email: String,
        code: String,
    ): PasswordResetResult<ResetToken> =
        call("validate-code", OPERATION_VALIDATE_CODE, ApiJson.encodeToString(ValidateCodeBody(email, code))) {
            val body = it.parseOrNull<ResetTokenBody>()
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
            ApiJson.encodeToString(UpdatePasswordBody(token.token, token.uuid, password)),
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
                var response = post(path, operationId, body)
                if (response.code == HttpStatus.UNAUTHORIZED) {
                    // The kept app token has expired: get a new one and try once more.
                    response.close()
                    appToken = null
                    response = post(path, operationId, body)
                }
                response.use {
                    failOnError(it)
                    PasswordResetResult.Success(onSuccess(it))
                }
            } catch (e: ResetException) {
                PasswordResetResult.Failure(e.error)
            } catch (_: IOException) {
                PasswordResetResult.Failure(PasswordResetError.NETWORK)
            }
        }

    private fun post(
        path: String,
        operationId: String,
        body: String,
    ): Response {
        val request =
            Request
                .Builder()
                .url(atlanticApiUrl.resolveOrThrow("$ACCOUNTS_PATH$path"))
                .header("Authorization", "Bearer ${appToken()}")
                .header("X-Operation-ID", operationId)
                .post(body.toRequestBody(JSON_MEDIA_TYPE))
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
            if (!response.isSuccessful) throw ResetException(PasswordResetError.SERVICE_UNAVAILABLE)
            response.parseOrNull<TokenBody>()?.accessToken?.takeIf { it.isNotEmpty() }
                ?: throw ResetException(PasswordResetError.SERVICE_UNAVAILABLE)
        }
    }

    private fun failOnError(response: Response) {
        if (response.isSuccessful) return
        val transient = response.code == HttpStatus.TOO_MANY_REQUESTS || response.code >= HttpStatus.SERVER_ERROR
        throw ResetException(if (transient) PasswordResetError.SERVICE_UNAVAILABLE else PasswordResetError.REJECTED)
    }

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
    }
}
