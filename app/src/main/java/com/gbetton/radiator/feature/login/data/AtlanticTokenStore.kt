package com.gbetton.radiator.feature.login.data

/**
 * Keeps in memory the Atlantic access token of the signed-in user, obtained at login, for the Atlantic API
 * calls made as that user. It is never written to disk.
 */
class AtlanticTokenStore {
    @Volatile
    var token: String? = null

    fun clear() {
        token = null
    }
}
