package com.gbetton.radiator.feature.addbridge.data

/** Adds a Cozytouch bridge to the user's account. */
interface BridgePairing {
    /** Whether the account has a Cozytouch bridge. */
    suspend fun hasBridge(): BridgeResult<Boolean>

    /** Adds the bridge whose label shows [pin] (0000-0000-0000) to the account's home, creating the home if needed. */
    suspend fun addBridge(pin: String): BridgeResult<Unit>
}

sealed interface BridgeResult<out T> {
    data class Success<T>(
        val value: T,
    ) : BridgeResult<T>

    data class Failure(
        val error: BridgeError,
    ) : BridgeResult<Nothing>
}

enum class BridgeError {
    /** The server could not be reached. */
    NETWORK,

    /** The server failed or is under maintenance. */
    SERVICE_UNAVAILABLE,

    /** The Atlantic session has expired and no remembered credentials can renew it: the user signs in again. */
    SESSION_EXPIRED,

    /** The server refused the bridge, for example because of a wrong PIN or a bridge already in another account. */
    REJECTED,

    /** The bridge could not be attached to the home. */
    FAILED,

    /** The bridge was still not attached after a few minutes. */
    TIMEOUT,
}

/** The PIN of a bridge label: 12 digits, grouped by 4 (0000-0000-0000). */
object BridgePin {
    const val DIGITS = 12
    private const val GROUP = 4
    private val PIN_IN_TEXT = Regex("""(\d{4})[-\s]?(\d{4})[-\s]?(\d{4})""")

    /** Keeps the digits of [input], up to [DIGITS]. */
    fun digits(input: String): String = input.filter(Char::isDigit).take(DIGITS)

    /** [digits] grouped by 4 with dashes, as on the label: "1234-5678-9012". */
    fun format(digits: String): String = digits.chunked(GROUP).joinToString("-")

    /** The digits of the first PIN found in the text of a scanned QR code, or null if there is none. */
    fun fromQrCode(text: String): String? =
        PIN_IN_TEXT
            .find(text)
            ?.groupValues
            ?.drop(1)
            ?.joinToString("")
}
