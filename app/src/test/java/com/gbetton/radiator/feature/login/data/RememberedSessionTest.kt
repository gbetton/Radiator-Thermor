package com.gbetton.radiator.feature.login.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RememberedSessionTest {
    private val credentials = Credentials("jane@example.com", "s3cret")
    private val store = FakeCredentialStore().apply { saved = credentials }
    private val autoReconnect =
        object : AutoReconnectStore {
            override var enabled = true
        }

    @Test
    fun `calls that find the session expired together sign in once`() =
        runTest {
            val pending = CompletableDeferred<LoginResult>()
            val login = FakeLogin { pending.await() }
            val session = RememberedSession(login, store, autoReconnect, StandardTestDispatcher(testScheduler))

            val first = async { session.signInAgain() }
            val second = async { session.signInAgain() }
            testScheduler.runCurrent()
            pending.complete(LoginResult.Success)

            assertEquals(LoginResult.Success, first.await())
            assertEquals(LoginResult.Success, second.await())
            assertEquals(1, login.calls)
        }

    @Test
    fun `a session found expired after another call signed in uses that sign in`() =
        runTest {
            val login = FakeLogin { LoginResult.Success }
            val session = RememberedSession(login, store, autoReconnect, StandardTestDispatcher(testScheduler))
            // Call B reads the generation before its request; call A then finds the session expired and signs in.
            val seenByB = session.generation
            assertEquals(LoginResult.Success, session.signInAgain())

            // B's answer, « session expired », comes back only now.
            assertEquals(LoginResult.Success, session.signInAgain(seenByB))
            assertEquals(1, login.calls)
        }

    @Test
    fun `a call after a failed sign in tries again`() =
        runTest {
            val login = FakeLogin { LoginResult.Failure(LoginError.NETWORK) }
            val session = RememberedSession(login, store, autoReconnect, StandardTestDispatcher(testScheduler))

            assertEquals(LoginResult.Failure(LoginError.NETWORK), session.signInAgain())
            assertEquals(LoginResult.Failure(LoginError.NETWORK), session.signInAgain())
            assertEquals(2, login.calls)
        }

    @Test
    fun `after a logout no sign in happens`() =
        runTest {
            val login = FakeLogin { LoginResult.Success }
            autoReconnect.enabled = false
            val session = RememberedSession(login, store, autoReconnect, StandardTestDispatcher(testScheduler))

            assertNull(session.signInAgain())
            assertEquals(0, login.calls)
        }

    private class FakeLogin(
        private val answer: suspend () -> LoginResult,
    ) : LoginRepository {
        var calls = 0

        override suspend fun login(credentials: Credentials): LoginResult {
            calls++
            return answer()
        }
    }
}
