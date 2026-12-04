package com.gbetton.radiator.feature.login

import com.gbetton.radiator.feature.login.data.AutoReconnectStore
import com.gbetton.radiator.feature.login.data.Credentials
import com.gbetton.radiator.feature.login.data.FakeCredentialStore
import com.gbetton.radiator.feature.login.data.LoginError
import com.gbetton.radiator.feature.login.data.LoginRepository
import com.gbetton.radiator.feature.login.data.LoginResult
import com.gbetton.radiator.feature.login.data.RememberedSession
import com.gbetton.radiator.feature.radiators.notification.RadiatorStatusScheduler
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

// setMain and resetMain are still marked experimental in kotlinx-coroutines-test.
@OptIn(ExperimentalCoroutinesApi::class)
class LoginViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val repository = FakeLoginRepository()
    private val store = FakeCredentialStore()
    private val scheduler = FakeScheduler()

    /** Off unless a test turns it on, so the form tests see the credentials without being signed in. */
    private val autoReconnect = FakeAutoReconnect(enabled = false)
    private val credentials = Credentials(username = "jane@example.com", password = "s3cret")

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private val session = RememberedSession(repository, store, autoReconnect, dispatcher)

    private fun createViewModel() =
        LoginViewModel(repository, store, scheduler, autoReconnect, session, ioDispatcher = dispatcher)

    @Test
    fun `a sign in on their own at launch and one in the background at the same time send a single login`() =
        runTest(dispatcher) {
            store.saved = credentials
            autoReconnect.enabled = true
            val pending = CompletableDeferred<LoginResult>()
            repository.pending = pending
            val viewModel = createViewModel()
            // The background status check finds the session expired at the same moment.
            val background = async { session.signInAgain() }
            advanceUntilIdle()

            pending.complete(LoginResult.Success)
            advanceUntilIdle()

            assertEquals(LoginResult.Success, background.await())
            assertEquals(credentials.username, viewModel.uiState.value.signedInAs)
            assertEquals(1, repository.logins)
        }

    /** Starts a view model that waits to sign in on its own, behind a sign in in the background still running. */
    private fun TestScope.launchBehindBackgroundSignIn(): Pair<LoginViewModel, CompletableDeferred<LoginResult>> {
        store.saved = credentials
        autoReconnect.enabled = true
        val pending = CompletableDeferred<LoginResult>()
        repository.pending = pending
        async { session.signInAgain() }
        runCurrent()
        val viewModel = createViewModel()
        advanceUntilIdle()
        return viewModel to pending
    }

    @Test
    fun `credentials deleted while signing in on their own do not come back in the form`() =
        runTest(dispatcher) {
            val (viewModel, pending) = launchBehindBackgroundSignIn()

            viewModel.deleteSavedCredentials()
            advanceUntilIdle()
            pending.complete(LoginResult.Failure(LoginError.NETWORK))
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertFalse(state.isReconnecting)
            assertNull(state.signedInAs)
            assertEquals("", state.username)
            assertEquals("", state.password)
            assertFalse(state.hasSavedCredentials)
        }

    @Test
    fun `a logout while signing in on their own shows the form filled in`() =
        runTest(dispatcher) {
            val (viewModel, pending) = launchBehindBackgroundSignIn()

            autoReconnect.enabled = false
            pending.complete(LoginResult.Failure(LoginError.NETWORK))
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertFalse(state.isReconnecting)
            assertNull(state.signedInAs)
            assertEquals(credentials.username, state.username)
            assertTrue(state.hasSavedCredentials)
            assertEquals(1, repository.logins)
        }

    @Test
    fun `at launch the remembered credentials sign in on their own`() =
        runTest(dispatcher) {
            store.saved = credentials
            autoReconnect.enabled = true
            val viewModel = createViewModel()
            runCurrent()

            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertEquals(credentials.username, state.signedInAs)
            assertFalse(state.isReconnecting)
            assertEquals(credentials, repository.lastCredentials)
            assertEquals(listOf("start"), scheduler.calls)
        }

    @Test
    fun `the reconnecting screen shows from the first frame only when a sign in on their own is coming`() {
        store.saved = credentials
        autoReconnect.enabled = true
        assertTrue(createViewModel().uiState.value.isReconnecting)

        autoReconnect.enabled = false
        assertFalse(createViewModel().uiState.value.isReconnecting)

        autoReconnect.enabled = true
        store.saved = null
        assertFalse(createViewModel().uiState.value.isReconnecting)
    }

    @Test
    fun `after signing in on their own then logging out the form is filled in`() =
        runTest(dispatcher) {
            store.saved = credentials
            autoReconnect.enabled = true
            val viewModel = createViewModel()
            advanceUntilIdle()

            viewModel.signOut(logOut = true)

            val state = viewModel.uiState.value
            assertEquals(credentials.username, state.username)
            assertEquals(credentials.password, state.password)
            assertTrue(state.rememberCredentials)
            assertEquals(credentials, store.saved)
        }

    @Test
    fun `the reconnecting screen shows while signing in on their own`() =
        runTest(dispatcher) {
            store.saved = credentials
            autoReconnect.enabled = true
            val pending = CompletableDeferred<LoginResult>()
            repository.pending = pending
            val viewModel = createViewModel()
            advanceUntilIdle()

            assertTrue(viewModel.uiState.value.isReconnecting)
            pending.complete(LoginResult.Success)
            advanceUntilIdle()
            assertFalse(viewModel.uiState.value.isReconnecting)
        }

    @Test
    fun `a failed reconnection shows the login screen with its error and the form filled in`() =
        runTest(dispatcher) {
            store.saved = credentials
            autoReconnect.enabled = true
            repository.result = LoginResult.Failure(LoginError.NETWORK)
            val viewModel = createViewModel()
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertNull(state.signedInAs)
            assertFalse(state.isReconnecting)
            assertTrue(state.reconnectFailed)
            assertEquals(LoginError.NETWORK, state.error)
            assertEquals(credentials.username, state.username)

            viewModel.onPasswordChange("other")
            assertFalse(viewModel.uiState.value.reconnectFailed)
        }

    @Test
    fun `after a logout the remembered credentials no longer sign in on their own`() =
        runTest(dispatcher) {
            val viewModel = createViewModel()
            fillForm(viewModel, remember = true)
            viewModel.signIn()
            advanceUntilIdle()
            assertTrue(autoReconnect.enabled)

            viewModel.signOut(logOut = true)
            assertFalse(autoReconnect.enabled)
            assertNull(viewModel.uiState.value.signedInAs)

            repository.lastCredentials = null
            createViewModel()
            advanceUntilIdle()
            assertNull(repository.lastCredentials)
        }

    @Test
    fun `an expired session keeps signing in on their own allowed`() =
        runTest(dispatcher) {
            autoReconnect.enabled = true
            val viewModel = createViewModel()

            viewModel.signOut()

            assertTrue(autoReconnect.enabled)
        }

    @Test
    fun `saved credentials prefill the form with remember me checked`() =
        runTest(dispatcher) {
            store.saved = credentials
            val viewModel = createViewModel()
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertEquals(credentials.username, state.username)
            assertEquals(credentials.password, state.password)
            assertTrue(state.rememberCredentials)
            assertTrue(state.hasSavedCredentials)
        }

    @Test
    fun `empty fields are flagged without calling the server`() =
        runTest(dispatcher) {
            val viewModel = createViewModel()
            viewModel.onUsernameChange("   ")
            viewModel.signIn()
            advanceUntilIdle()

            assertTrue(viewModel.uiState.value.usernameMissing)
            assertTrue(viewModel.uiState.value.passwordMissing)
            assertNull(repository.lastCredentials)
        }

    @Test
    fun `successful login with remember me saves the credentials`() =
        runTest(dispatcher) {
            val viewModel = createViewModel()
            fillForm(viewModel, remember = true)
            viewModel.signIn()
            advanceUntilIdle()

            assertEquals(credentials, repository.lastCredentials)
            assertEquals(credentials, store.saved)
            assertEquals(credentials.username, viewModel.uiState.value.signedInAs)
            assertTrue(viewModel.uiState.value.hasSavedCredentials)
        }

    @Test
    fun `username is trimmed before signing in`() =
        runTest(dispatcher) {
            val viewModel = createViewModel()
            viewModel.onUsernameChange("  jane@example.com ")
            viewModel.onPasswordChange(credentials.password)
            viewModel.signIn()
            advanceUntilIdle()

            assertEquals(credentials, repository.lastCredentials)
        }

    @Test
    fun `successful login without remember me deletes saved credentials`() =
        runTest(dispatcher) {
            store.saved = credentials
            val viewModel = createViewModel()
            advanceUntilIdle()
            viewModel.onRememberCredentialsChange(false)
            viewModel.signIn()
            advanceUntilIdle()

            assertNull(store.saved)
            assertFalse(viewModel.uiState.value.hasSavedCredentials)
            assertEquals(credentials.username, viewModel.uiState.value.signedInAs)
        }

    @Test
    fun `failed login shows the error and keeps saved credentials unchanged`() =
        runTest(dispatcher) {
            repository.result = LoginResult.Failure(LoginError.INVALID_CREDENTIALS)
            val viewModel = createViewModel()
            fillForm(viewModel, remember = true)
            viewModel.signIn()
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertEquals(LoginError.INVALID_CREDENTIALS, state.error)
            assertFalse(state.isLoading)
            assertNull(state.signedInAs)
            assertNull(store.saved)
        }

    @Test
    fun `editing a field clears the error`() =
        runTest(dispatcher) {
            repository.result = LoginResult.Failure(LoginError.NETWORK)
            val viewModel = createViewModel()
            fillForm(viewModel, remember = false)
            viewModel.signIn()
            advanceUntilIdle()
            viewModel.onPasswordChange("other")

            assertNull(viewModel.uiState.value.error)
        }

    @Test
    fun `login is in progress until the server answers`() =
        runTest(dispatcher) {
            val answer = CompletableDeferred<LoginResult>()
            repository.pending = answer
            val viewModel = createViewModel()
            fillForm(viewModel, remember = false)
            viewModel.signIn()
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.isLoading)

            answer.complete(LoginResult.Success)
            advanceUntilIdle()
            assertFalse(viewModel.uiState.value.isLoading)
        }

    @Test
    fun `deleting saved credentials clears the store and the form`() =
        runTest(dispatcher) {
            store.saved = credentials
            val viewModel = createViewModel()
            advanceUntilIdle()
            viewModel.deleteSavedCredentials()
            advanceUntilIdle()

            assertNull(store.saved)
            assertEquals(LoginUiState(), viewModel.uiState.value)
        }

    @Test
    fun `signing out forgets the password unless it is saved`() =
        runTest(dispatcher) {
            val viewModel = createViewModel()
            fillForm(viewModel, remember = false)
            viewModel.signIn()
            advanceUntilIdle()
            viewModel.signOut()

            val state = viewModel.uiState.value
            assertNull(state.signedInAs)
            assertEquals(credentials.username, state.username)
            assertEquals("", state.password)
            assertEquals(1, repository.logouts)
        }

    @Test
    fun `after a password reset the address is filled in and a message shows until the form changes`() =
        runTest(dispatcher) {
            val viewModel = createViewModel()
            advanceUntilIdle()
            fillForm(viewModel, remember = false)

            viewModel.onPasswordReset("john@example.com")

            val state = viewModel.uiState.value
            assertEquals("john@example.com", state.username)
            assertEquals("", state.password)
            assertEquals(LoginConfirmation.PASSWORD_RESET, state.confirmation)

            viewModel.onPasswordChange("n3w")
            assertNull(viewModel.uiState.value.confirmation)
        }

    @Test
    fun `after an account creation the address is filled in and a message shows until the form changes`() =
        runTest(dispatcher) {
            val viewModel = createViewModel()
            advanceUntilIdle()
            fillForm(viewModel, remember = false)

            viewModel.onAccountCreated("new@example.com")

            val state = viewModel.uiState.value
            assertEquals("new@example.com", state.username)
            assertEquals("", state.password)
            assertEquals(LoginConfirmation.ACCOUNT_CREATED, state.confirmation)

            viewModel.onUsernameChange("other@example.com")
            assertNull(viewModel.uiState.value.confirmation)
        }

    private fun fillForm(
        viewModel: LoginViewModel,
        remember: Boolean,
    ) {
        viewModel.onUsernameChange(credentials.username)
        viewModel.onPasswordChange(credentials.password)
        viewModel.onRememberCredentialsChange(remember)
    }

    @Test
    fun `the background status check runs only with remembered credentials`() =
        runTest(dispatcher) {
            val viewModel = createViewModel()
            viewModel.onUsernameChange(credentials.username)
            viewModel.onPasswordChange(credentials.password)
            viewModel.onRememberCredentialsChange(true)
            viewModel.signIn()
            advanceUntilIdle()
            assertEquals(listOf("start"), scheduler.calls)

            viewModel.signOut()
            assertEquals(listOf("start", "stop"), scheduler.calls)

            viewModel.onRememberCredentialsChange(false)
            viewModel.signIn()
            advanceUntilIdle()
            assertEquals(listOf("start", "stop", "stop"), scheduler.calls)
        }

    @Test
    fun `deleting the saved credentials stops the background status check`() =
        runTest(dispatcher) {
            store.saved = credentials
            val viewModel = createViewModel()
            advanceUntilIdle()

            viewModel.deleteSavedCredentials()
            advanceUntilIdle()

            assertEquals(listOf("stop"), scheduler.calls)
        }

    private class FakeAutoReconnect(
        override var enabled: Boolean,
    ) : AutoReconnectStore

    private class FakeLoginRepository : LoginRepository {
        var result: LoginResult = LoginResult.Success
        var pending: CompletableDeferred<LoginResult>? = null
        var lastCredentials: Credentials? = null
        var logins = 0
        var logouts = 0

        override suspend fun login(credentials: Credentials): LoginResult {
            logins++
            lastCredentials = credentials
            return pending?.await() ?: result
        }

        override fun logout() {
            logouts++
        }
    }

    private class FakeScheduler : RadiatorStatusScheduler {
        val calls = mutableListOf<String>()

        override fun start() {
            calls += "start"
        }

        override fun stop() {
            calls += "stop"
        }
    }
}
