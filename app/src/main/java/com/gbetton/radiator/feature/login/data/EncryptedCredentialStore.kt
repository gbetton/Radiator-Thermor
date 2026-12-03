package com.gbetton.radiator.feature.login.data

import android.content.SharedPreferences
import androidx.core.content.edit
import com.gbetton.radiator.core.security.StringCipher
import java.security.GeneralSecurityException

/**
 * Stores the credentials in [preferences], encrypted with [cipher]: neither the username nor the
 * password is ever written in plaintext. Shared preferences are excluded from backups, see
 * `res/xml/backup_rules.xml`.
 */
class EncryptedCredentialStore(
    private val preferences: SharedPreferences,
    private val cipher: StringCipher,
) : CredentialStore {
    override fun load(): Credentials? {
        val username = preferences.getString(KEY_USERNAME, null)
        val password = preferences.getString(KEY_PASSWORD, null)
        if (username == null || password == null) return null
        return try {
            Credentials(username = cipher.decrypt(username), password = cipher.decrypt(password))
        } catch (_: GeneralSecurityException) {
            // The key is gone or the data is corrupt (for example after a device restore):
            // drop the unreadable data so the user simply signs in again.
            clear()
            null
        }
    }

    override fun save(credentials: Credentials) {
        preferences.edit {
            putString(KEY_USERNAME, cipher.encrypt(credentials.username))
            putString(KEY_PASSWORD, cipher.encrypt(credentials.password))
        }
    }

    override fun clear() {
        preferences.edit {
            remove(KEY_USERNAME)
            remove(KEY_PASSWORD)
        }
    }

    override fun hasSaved(): Boolean = preferences.contains(KEY_USERNAME) && preferences.contains(KEY_PASSWORD)

    companion object {
        const val PREFERENCES_NAME = "cozytouch_credentials"
        const val KEY_ALIAS = "cozytouch_credentials_key"
        private const val KEY_USERNAME = "username"
        private const val KEY_PASSWORD = "password"
    }
}
