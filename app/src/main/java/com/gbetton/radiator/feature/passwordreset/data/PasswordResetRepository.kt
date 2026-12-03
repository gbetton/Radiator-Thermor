package com.gbetton.radiator.feature.passwordreset.data

/** Resets the password of a Cozytouch account: an emailed code proves the user owns the address. */
interface PasswordResetRepository {
    /** Asks Atlantic to email a reset code to [email]. */
    suspend fun requestCode(email: String): PasswordResetResult<Unit>

    /** Exchanges the emailed [code] for a [ResetToken] that allows choosing a new password. */
    suspend fun validateCode(
        email: String,
        code: String,
    ): PasswordResetResult<ResetToken>

    /** Replaces the account password with [password]. */
    suspend fun updatePassword(
        token: ResetToken,
        password: String,
    ): PasswordResetResult<Unit>
}

/** Proof that the user received the emailed code, returned by [PasswordResetRepository.validateCode]. */
data class ResetToken(
    val token: String,
    val uuid: String,
) {
    override fun toString(): String = "ResetToken(***)"
}

sealed interface PasswordResetResult<out T> {
    data class Success<T>(
        val value: T,
    ) : PasswordResetResult<T>

    data class Failure(
        val error: PasswordResetError,
    ) : PasswordResetResult<Nothing>
}

enum class PasswordResetError {
    /** The server could not be reached. */
    NETWORK,

    /** The server failed or is under maintenance. */
    SERVICE_UNAVAILABLE,

    /** The server refused the request: unknown address, wrong or expired code, or rejected password. */
    REJECTED,
}
