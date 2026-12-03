package com.gbetton.radiator.feature.createaccount

import com.gbetton.radiator.feature.createaccount.data.AccountCreationError
import com.gbetton.radiator.feature.createaccount.data.AccountCreationRepository
import com.gbetton.radiator.feature.createaccount.data.AccountCreationResult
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
class CreateAccountViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val repository = FakeRepository()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun filledViewModel(): CreateAccountViewModel =
        CreateAccountViewModel(repository, "").apply {
            onEmailChange(" jane@example.com ")
            onPasswordChange("S3cret!pass")
            onConfirmationChange("S3cret!pass")
            onTermsAcceptedChange(true)
        }

    @Test
    fun `the address typed on the login screen is prefilled`() {
        val viewModel = CreateAccountViewModel(repository, " jane@example.com ")

        assertEquals("jane@example.com", viewModel.uiState.value.email)
        assertFalse(viewModel.uiState.value.termsAccepted)
    }

    @Test
    fun `an empty form flags every field without calling the server`() =
        runTest(dispatcher) {
            val viewModel = CreateAccountViewModel(repository, "")
            viewModel.createAccount()
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertTrue(state.emailMissing)
            assertTrue(state.passwordMissing)
            assertFalse(state.passwordsDiffer)
            assertTrue(state.termsMissing)
            assertEquals(emptyList<String>(), repository.calls)
        }

    @Test
    fun `different passwords are flagged without calling the server`() =
        runTest(dispatcher) {
            val viewModel = filledViewModel()
            viewModel.onConfirmationChange("S3cret!pas")
            viewModel.createAccount()
            advanceUntilIdle()

            assertTrue(viewModel.uiState.value.passwordsDiffer)
            assertEquals(emptyList<String>(), repository.calls)
        }

    @Test
    fun `terms that are not accepted are flagged without calling the server`() =
        runTest(dispatcher) {
            val viewModel = filledViewModel()
            viewModel.onTermsAcceptedChange(false)
            viewModel.createAccount()
            advanceUntilIdle()

            assertTrue(viewModel.uiState.value.termsMissing)
            assertEquals(emptyList<String>(), repository.calls)

            viewModel.onTermsAcceptedChange(true)
            assertFalse(viewModel.uiState.value.termsMissing)
        }

    @Test
    fun `a filled form creates the account with the trimmed address, then closes`() =
        runTest(dispatcher) {
            val viewModel = filledViewModel()
            viewModel.createAccount()
            advanceUntilIdle()

            assertEquals(listOf("jane@example.com:S3cret!pass"), repository.calls)
            val state = viewModel.uiState.value
            assertTrue(state.isDone)
            assertEquals("jane@example.com", state.email)
            assertEquals("", state.password)
            assertEquals("", state.confirmation)
        }

    @Test
    fun `a failure shows its error until a field changes`() =
        runTest(dispatcher) {
            repository.result = AccountCreationResult.Failure(AccountCreationError.EMAIL_TAKEN)
            val viewModel = filledViewModel()
            viewModel.createAccount()
            advanceUntilIdle()

            assertEquals(AccountCreationError.EMAIL_TAKEN, viewModel.uiState.value.error)
            assertFalse(viewModel.uiState.value.isDone)
            assertFalse(viewModel.uiState.value.isLoading)

            viewModel.onEmailChange("john@example.com")
            assertNull(viewModel.uiState.value.error)
        }

    @Test
    fun `a second tap while the account is being created is ignored`() =
        runTest(dispatcher) {
            val pending = CompletableDeferred<AccountCreationResult>()
            repository.pending = pending
            val viewModel = filledViewModel()
            viewModel.createAccount()
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.isLoading)

            viewModel.createAccount()
            pending.complete(AccountCreationResult.Success)
            advanceUntilIdle()

            assertEquals(1, repository.calls.size)
        }

    private class FakeRepository : AccountCreationRepository {
        val calls = mutableListOf<String>()
        var result: AccountCreationResult = AccountCreationResult.Success
        var pending: CompletableDeferred<AccountCreationResult>? = null

        override suspend fun createAccount(
            email: String,
            password: String,
        ): AccountCreationResult {
            calls += "$email:$password"
            return pending?.await() ?: result
        }
    }
}
