package com.gbetton.radiator.feature.login.data

/** Signs the user in to the Overkiz platform. */
interface LoginRepository {
    /** Authenticates with the given Cozytouch account and opens an Overkiz session on success. */
    suspend fun login(credentials: Credentials): LoginResult

    /** Forgets what the last login kept in memory for the signed-in user. */
    fun logout() = Unit
}

/** A Cozytouch account. [toString] hides the password so it never ends up in logs. */
data class Credentials(
    val username: String,
    val password: String,
) {
    override fun toString(): String = "Credentials(username=$username, password=***)"
}

/** Outcome of a login attempt. */
sealed interface LoginResult {
    data object Success : LoginResult

    data class Failure(
        val error: LoginError,
    ) : LoginResult
}

/** Why a login failed, grouped by what the user can do about it. */
enum class LoginError {
    /** The username or password is wrong: the user must correct them. */
    INVALID_CREDENTIALS,

    /** The server could not be reached: the user should check their connection. */
    NETWORK,

    /** Too many attempts: the user should wait before trying again. */
    TOO_MANY_REQUESTS,

    /** Cozytouch or Overkiz failed or is under maintenance: the user should try again later. */
    SERVICE_UNAVAILABLE,
}
