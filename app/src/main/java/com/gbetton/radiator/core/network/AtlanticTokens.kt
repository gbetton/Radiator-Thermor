package com.gbetton.radiator.core.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.Request

/** OAuth tokens of the Atlantic API, as the Cozytouch app asks for them. */
object AtlanticTokens {
    /** Asks the Atlantic API for a token with [grant], authorized by the client credentials of the Cozytouch app. */
    fun request(
        atlanticApiUrl: HttpUrl,
        grant: FormBody,
    ): Request =
        Request
            .Builder()
            .url(atlanticApiUrl.resolveOrThrow("token"))
            .header("Authorization", "Basic $COZYTOUCH_CLIENT_CREDENTIALS")
            .post(grant)
            .build()

    /** The grant that signs a Cozytouch user in with their [email] and [password]. */
    fun passwordGrant(
        email: String,
        password: String,
    ): FormBody =
        FormBody
            .Builder()
            .add("grant_type", "password")
            .add("username", ATLANTIC_USERNAME_PREFIX + email)
            .add("password", password)
            .build()

    /** The grant that authorizes the app itself, for what a user does before they can sign in. */
    fun clientCredentialsGrant(): FormBody = FormBody.Builder().add("grant_type", "client_credentials").build()

    /** Answer of the token endpoint: a token, or the reason it was refused. */
    @Serializable
    data class Response(
        @SerialName("access_token") val accessToken: String? = null,
        val error: String? = null,
    )
}
