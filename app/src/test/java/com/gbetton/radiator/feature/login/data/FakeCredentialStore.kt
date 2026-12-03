package com.gbetton.radiator.feature.login.data

/** Credential store of the unit tests: it keeps the [saved] credentials in memory. */
class FakeCredentialStore : CredentialStore {
    var saved: Credentials? = null

    override fun load(): Credentials? = saved

    override fun save(credentials: Credentials) {
        saved = credentials
    }

    override fun clear() {
        saved = null
    }
}
