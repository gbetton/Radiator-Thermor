package com.gbetton.radiator.feature.createaccount.data

import com.gbetton.radiator.core.network.ATLANTIC_API_URL
import com.gbetton.radiator.core.network.ApiJson
import com.gbetton.radiator.core.network.AppTokenException
import com.gbetton.radiator.core.network.AtlanticAppClient
import com.gbetton.radiator.core.network.AtlanticTokens
import com.gbetton.radiator.core.network.isTransientError
import com.gbetton.radiator.core.network.parseOrNull
import com.gbetton.radiator.core.network.resolveOrThrow
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.net.URLEncoder
import java.util.Locale

/**
 * Creates a Cozytouch account through the Atlantic API, as the Cozytouch app does. This API is not
 * documented: the requests below were read from the Cozytouch app (version 3.35.0). Like that app, it
 * checks that the address is free and that the password is strong enough, creates the account, then
 * signs in with it to accept the terms of use.
 *
 * Unlike the Cozytouch app, it does not describe the user's home (address, surface area, heating), which
 * that app asks for before creating the account.
 */
class AtlanticAccountCreationRepository(
    private val client: OkHttpClient,
    private val atlanticApiUrl: HttpUrl = ATLANTIC_API_URL.toHttpUrl(),
    private val locale: () -> Locale = Locale::getDefault,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : AccountCreationRepository {
    private val appClient = AtlanticAppClient(client, atlanticApiUrl)

    override suspend fun createAccount(
        email: String,
        password: String,
    ): AccountCreationResult =
        withContext(ioDispatcher) {
            try {
                if (isTaken(email)) throw CreationException(AccountCreationError.EMAIL_TAKEN)
                if (!isStrong(password)) throw CreationException(AccountCreationError.WEAK_PASSWORD)
                create(email, password)
                acceptTermsOfUse(email, password)
                AccountCreationResult.Success
            } catch (e: CreationException) {
                AccountCreationResult.Failure(e.error)
            } catch (_: AppTokenException) {
                AccountCreationResult.Failure(AccountCreationError.SERVICE_UNAVAILABLE)
            } catch (_: IOException) {
                AccountCreationResult.Failure(AccountCreationError.NETWORK)
            }
        }

    /** Whether an account, Cozytouch or single sign-on, already uses [email]. */
    private fun isTaken(email: String): Boolean =
        appClient
            .execute("$MAGELLAN_PATH$VALIDATE_USER_PATH?userId=${email.urlEncoded()}") {
                header("X-Operation-ID", OPERATION_VALIDATE_USER).get()
            }.use { response ->
                failOnError(response)
                // An answer the app cannot read does not block the creation, which fails if the address is taken.
                val user = response.parseOrNull<ValidateUserBody>() ?: return@use false
                user.existGacoma || user.existSSO
            }

    /** Whether the server accepts [password] as strong enough. */
    private fun isStrong(password: String): Boolean =
        appClient
            .execute("${MAGELLAN_PATH}validations/password") {
                header("X-Operation-ID", OPERATION_VALIDATE_PASSWORD)
                    .post(ApiJson.encodeToString(PasswordBody(password)).toRequestBody(JSON_MEDIA_TYPE))
            }.use { response ->
                failOnError(response)
                // As for the address, the creation itself refuses a weak password if this answer is unreadable.
                response.parseOrNull<Boolean>() ?: true
            }

    private fun create(
        email: String,
        password: String,
    ) {
        val account =
            AccountBody(
                userId = email,
                emailAddress = email,
                password = password,
                locale = locale().toLanguageTag(),
                preferedBrand = BRAND_THERMOR,
                currency = CURRENCY_EURO,
                phoneNumber = "",
                firstName = "",
                lastName = "",
                createSSOAccount = false,
            )
        appClient
            .execute("${MAGELLAN_PATH}accounts") {
                header("X-Operation-ID", OPERATION_CREATE_ACCOUNT)
                    .post(ApiJson.encodeToString(account).toRequestBody(JSON_MEDIA_TYPE))
            }.use(::failOnError)
    }

    /**
     * Records that the user accepted the terms of use, as the user. The account exists at this point: if
     * this step fails, the user can still sign in, and the Cozytouch app asks them to accept the terms again.
     */
    private fun acceptTermsOfUse(
        email: String,
        password: String,
    ) {
        try {
            val token = userToken(email, password) ?: return
            val request =
                Request
                    .Builder()
                    .url(atlanticApiUrl.resolveOrThrow("${MAGELLAN_PATH}cgus/accept"))
                    .header("Authorization", "Bearer $token")
                    .header("X-Operation-ID", OPERATION_ACCEPT_TERMS)
                    // The Cozytouch app sends an empty JSON string.
                    .post("\"\"".toRequestBody(JSON_MEDIA_TYPE))
                    .build()
            client.newCall(request).execute().close()
        } catch (_: IOException) {
            // See above: the account is created even if the terms could not be recorded.
        }
    }

    /** Signs in with the new account on the Atlantic API, or returns null if the API refuses. */
    private fun userToken(
        email: String,
        password: String,
    ): String? =
        client
            .newCall(
                AtlanticTokens.request(atlanticApiUrl, AtlanticTokens.passwordGrant(email, password)),
            ).execute()
            .use { response ->
                if (!response.isSuccessful) return@use null
                response.parseOrNull<AtlanticTokens.Response>()?.accessToken?.takeIf { it.isNotEmpty() }
            }

    private fun failOnError(response: Response) {
        if (response.isSuccessful) return
        throw CreationException(
            if (response.isTransientError) AccountCreationError.SERVICE_UNAVAILABLE else AccountCreationError.REJECTED,
        )
    }

    private fun String.urlEncoded(): String = URLEncoder.encode(this, Charsets.UTF_8.name())

    private class CreationException(
        val error: AccountCreationError,
    ) : Exception(error.name)

    @Serializable
    private data class ValidateUserBody(
        val existGacoma: Boolean = false,
        val existSSO: Boolean = false,
    )

    @Serializable
    private data class PasswordBody(
        val password: String,
    )

    /**
     * The fields the Cozytouch app sends; it leaves the name and phone number empty too. They have no default
     * values, which [ApiJson] would leave out of the request.
     */
    @Serializable
    private data class AccountBody(
        val userId: String,
        val emailAddress: String,
        val password: String,
        val locale: String,
        val preferedBrand: Int,
        val currency: Int,
        val phoneNumber: String,
        val firstName: String,
        val lastName: String,
        val createSSOAccount: Boolean,
    )

    private companion object {
        const val MAGELLAN_PATH = "magellan/"
        const val VALIDATE_USER_PATH = "validations/user"
        const val OPERATION_VALIDATE_USER = "GacomaWcfService.ValidationService.IsUserValid"
        const val OPERATION_VALIDATE_PASSWORD = "GacomaWcfService.ValidationService.IsPasswordSecured"
        const val OPERATION_CREATE_ACCOUNT = "GacomaWcfService.AccountService.CreateUserAccount"
        const val OPERATION_ACCEPT_TERMS = "GacomaWcfService.AccountService.AcceptCGU"

        /** Brand codes of the Cozytouch app: 1 Atlantic, 2 Thermor, 3 Sauter. */
        const val BRAND_THERMOR = 2

        /** The only currency code the Cozytouch app sends when creating an account. */
        const val CURRENCY_EURO = 101
        val JSON_MEDIA_TYPE = "application/json".toMediaType()
    }
}
