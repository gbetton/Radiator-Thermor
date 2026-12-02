package com.thermor.radiator.feature.passwordreset

import com.thermor.radiator.feature.passwordreset.data.PasswordResetError
import com.thermor.radiator.feature.passwordreset.data.PasswordResetRepository
import com.thermor.radiator.feature.passwordreset.data.PasswordResetResult
import com.thermor.radiator.feature.passwordreset.data.ResetToken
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
class PasswordResetViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val repository = FakeRepository()
    private val token = ResetToken("reset-token", "uuid-1")

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `the address typed on the login screen is prefilled`() {
        val viewModel = PasswordResetViewModel(repository, " jane@example.com ")

        assertEquals("jane@example.com", viewModel.uiState.value.email)
        assertEquals(PasswordResetStep.EMAIL, viewModel.uiState.value.step)
    }

    @Test
    fun `the code keeps only its first 6 digits`() {
        val viewModel = PasswordResetViewModel(repository, "jane@example.com")

        viewModel.onCodeChange("12 3a4567")

        assertEquals("123456", viewModel.uiState.value.code)
    }

    @Test
    fun `an empty address is flagged without calling the server`() =
        runTest(dispatcher) {
            val viewModel = PasswordResetViewModel(repository, "")
            viewModel.sendCode()
            advanceUntilIdle()

            assertTrue(viewModel.uiState.value.emailMissing)
            assertEquals(emptyList<String>(), repository.calls)
        }

    @Test
    fun `the whole reset goes from the address to the new password`() =
        runTest(dispatcher) {
            repository.tokenResult = PasswordResetResult.Success(token)
            val viewModel = PasswordResetViewModel(repository, "")
            viewModel.onEmailChange("jane@example.com ")
            viewModel.sendCode()
            advanceUntilIdle()
            assertEquals(PasswordResetStep.CODE, viewModel.uiState.value.step)

            viewModel.onCodeChange(" 123456 ")
            viewModel.validateCode()
            advanceUntilIdle()
            assertEquals(PasswordResetStep.NEW_PASSWORD, viewModel.uiState.value.step)

            viewModel.onPasswordChange("n3w")
            viewModel.onConfirmationChange("n3w")
            viewModel.savePassword()
            advanceUntilIdle()

            assertTrue(viewModel.uiState.value.isDone)
            assertEquals("jane@example.com", viewModel.uiState.value.email)
            assertEquals(
                listOf("code jane@example.com", "validate jane@example.com 123456", "update $token n3w"),
                repository.calls,
            )
        }

    @Test
    fun `a failure keeps the step and shows the error`() =
        runTest(dispatcher) {
            repository.tokenResult = PasswordResetResult.Failure(PasswordResetError.REJECTED)
            val viewModel = PasswordResetViewModel(repository, "jane@example.com")
            viewModel.sendCode()
            advanceUntilIdle()

            viewModel.onCodeChange("000000")
            viewModel.validateCode()
            advanceUntilIdle()

            assertEquals(PasswordResetStep.CODE, viewModel.uiState.value.step)
            assertEquals(PasswordResetError.REJECTED, viewModel.uiState.value.error)
            assertFalse(viewModel.uiState.value.isLoading)
        }

    @Test
    fun `resending the code says so and clears the typed code`() =
        runTest(dispatcher) {
            val viewModel = PasswordResetViewModel(repository, "jane@example.com")
            viewModel.sendCode()
            advanceUntilIdle()
            viewModel.onCodeChange("12")

            viewModel.resendCode()
            advanceUntilIdle()

            assertTrue(viewModel.uiState.value.codeResent)
            assertEquals("", viewModel.uiState.value.code)
            assertEquals(listOf("code jane@example.com", "code jane@example.com"), repository.calls)
        }

    @Test
    fun `different passwords are flagged without calling the server`() =
        runTest(dispatcher) {
            repository.tokenResult = PasswordResetResult.Success(token)
            val viewModel = PasswordResetViewModel(repository, "jane@example.com")
            viewModel.sendCode()
            advanceUntilIdle()
            viewModel.onCodeChange("123456")
            viewModel.validateCode()
            advanceUntilIdle()

            viewModel.onPasswordChange("n3w")
            viewModel.onConfirmationChange("other")
            viewModel.savePassword()
            advanceUntilIdle()

            assertTrue(viewModel.uiState.value.passwordsDiffer)
            assertFalse(viewModel.uiState.value.isDone)
            assertNull(repository.calls.firstOrNull { it.startsWith("update") })
        }

    private class FakeRepository : PasswordResetRepository {
        val calls = mutableListOf<String>()
        var tokenResult: PasswordResetResult<ResetToken> = PasswordResetResult.Success(ResetToken("t", "u"))

        override suspend fun requestCode(email: String): PasswordResetResult<Unit> {
            calls += "code $email"
            return PasswordResetResult.Success(Unit)
        }

        override suspend fun validateCode(
            email: String,
            code: String,
        ): PasswordResetResult<ResetToken> {
            calls += "validate $email $code"
            return tokenResult
        }

        override suspend fun updatePassword(
            token: ResetToken,
            password: String,
        ): PasswordResetResult<Unit> {
            calls += "update $token $password"
            return PasswordResetResult.Success(Unit)
        }
    }
}
