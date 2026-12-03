package com.gbetton.radiator.feature.createaccount.data

/** Creates Cozytouch accounts. */
interface AccountCreationRepository {
    /**
     * Creates a Cozytouch account for [email] with [password], and records that the user accepted the
     * Cozytouch terms of use. The user then signs in with them.
     */
    suspend fun createAccount(
        email: String,
        password: String,
    ): AccountCreationResult
}

sealed interface AccountCreationResult {
    data object Success : AccountCreationResult

    data class Failure(
        val error: AccountCreationError,
    ) : AccountCreationResult
}

enum class AccountCreationError {
    /** The server could not be reached. */
    NETWORK,

    /** The server failed or is under maintenance. */
    SERVICE_UNAVAILABLE,

    /** An account already exists for this address. */
    EMAIL_TAKEN,

    /** The server considers the password too weak. */
    WEAK_PASSWORD,

    /** The server refused to create the account, for example because of an invalid address. */
    REJECTED,
}
