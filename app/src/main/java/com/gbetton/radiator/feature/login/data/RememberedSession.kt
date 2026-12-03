package com.gbetton.radiator.feature.login.data

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Opens a new Overkiz session with the credentials the user chose to remember, for work done in the background. */
class RememberedSession(
    private val loginRepository: LoginRepository,
    private val credentialStore: CredentialStore,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    /** Signs in again. Returns null when no credentials are remembered. */
    suspend fun signInAgain(): LoginResult? {
        val credentials = withContext(ioDispatcher) { credentialStore.load() } ?: return null
        return loginRepository.login(credentials)
    }
}
