package com.gbetton.radiator.feature.login.data

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Opens a new Overkiz session with the credentials the user chose to remember, when the app signs in again on
 * its own: at launch, when the session expires, and for work done in the background.
 */
class RememberedSession(
    private val loginRepository: LoginRepository,
    private val credentialStore: CredentialStore,
    private val autoReconnect: AutoReconnectStore,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val mutex = Mutex()

    /**
     * Incremented by each successful sign in. A call reads it before the request that may find the session
     * expired, and passes it to [signInAgain], which can then tell whether another call signed in meanwhile.
     */
    @Volatile
    var generation = 0
        private set

    /**
     * Signs in again. Returns null when no credentials are remembered, or after a logout. Calls that find the
     * session expired at the same time sign in once: when another call signed in since [seenGeneration], read
     * before the failed request, its session is used instead of opening one more, which could end it.
     */
    suspend fun signInAgain(seenGeneration: Int = generation): LoginResult? =
        mutex.withLock {
            if (generation != seenGeneration) return@withLock LoginResult.Success
            val credentials = withContext(ioDispatcher) { credentials() } ?: return@withLock null
            loginRepository.login(credentials).also { if (it == LoginResult.Success) generation++ }
        }

    /** The remembered credentials the app may sign in with on its own, or null. */
    fun credentials(): Credentials? = if (autoReconnect.enabled) credentialStore.load() else null
}
