package com.gbetton.radiator.feature.settings.data

/** Removes radiators from the user's Cozytouch account. */
interface RadiatorRemoval {
    /** Removes the radiator whose Overkiz device URL is [radiatorId] from the account and its Cozytouch bridge. */
    suspend fun remove(radiatorId: String): RemovalResult
}

sealed interface RemovalResult {
    data object Success : RemovalResult

    data class Failure(
        val error: RemovalError,
    ) : RemovalResult
}

enum class RemovalError {
    /** The server could not be reached. */
    NETWORK,

    /** The server failed or is under maintenance. */
    SERVICE_UNAVAILABLE,

    /** The Atlantic session has expired and no remembered credentials can renew it: the user signs in again. */
    SESSION_EXPIRED,

    /** The account has no such radiator, for example because it was already removed. */
    NOT_FOUND,

    /** The server refused to remove the radiator. */
    REJECTED,
}
