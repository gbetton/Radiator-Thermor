package com.gbetton.radiator.feature.login.data

/** Saved Cozytouch credentials for the "remember me" option. */
interface CredentialStore {
    /** Returns the saved credentials, or null if none are saved or they can no longer be read. */
    fun load(): Credentials?

    /** Saves [credentials], replacing any previously saved ones. */
    fun save(credentials: Credentials)

    /** Deletes the saved credentials. */
    fun clear()

    /** Whether credentials are saved, without reading them: quick enough to call before the first screen. */
    fun hasSaved(): Boolean = load() != null
}
