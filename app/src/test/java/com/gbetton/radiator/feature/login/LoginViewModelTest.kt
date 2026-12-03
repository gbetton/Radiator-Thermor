package com.gbetton.radiator.feature.login

import com.gbetton.radiator.feature.login.data.CredentialStore
import com.gbetton.radiator.feature.login.data.Credentials
import com.gbetton.radiator.feature.login.data.LoginError
import com.gbetton.radiator.feature.login.data.LoginRepository
import com.gbetton.radiator.feature.login.data.LoginResult
import com.gbetton.radiator.feature.radiators.notification.RadiatorStatusScheduler
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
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
    private val credentials = Credentials(username = "jane@example.com", password = "s3cret")

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun createViewModel() = LoginViewModel(repository, store, scheduler, ioDispatcher = dispatcher)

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

    private class FakeLoginRepository : LoginRepository {
        var result: LoginResult = LoginResult.Success
        var pending: CompletableDeferred<LoginResult>? = null
        var lastCredentials: Credentials? = null
        var logouts = 0

        override suspend fun login(credentials: Credentials): LoginResult {
            lastCredentials = credentials
            return pending?.await() ?: result
        }

        override fun logout() {
            logouts++
        }
    }

    private class FakeCredentialStore : CredentialStore {
        var saved: Credentials? = null

        override fun load(): Credentials? = saved

        override fun save(credentials: Credentials) {
            saved = credentials
        }

        override fun clear() {
            saved = null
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
