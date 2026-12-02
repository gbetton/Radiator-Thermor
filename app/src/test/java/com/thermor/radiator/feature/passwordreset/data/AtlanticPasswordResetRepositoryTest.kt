package com.thermor.radiator.feature.passwordreset.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class AtlanticPasswordResetRepositoryTest {
    private val server = MockWebServer()
    private lateinit var repository: AtlanticPasswordResetRepository

    @Before
    fun setUp() {
        server.start()
        repository =
            AtlanticPasswordResetRepository(
                client = OkHttpClient(),
                atlanticApiUrl = server.url("/atlantic/"),
                language = { "fr" },
                ioDispatcher = Dispatchers.Unconfined,
            )
    }

    @After
    fun tearDown() {
        server.close()
    }

    private fun json(
        code: Int,
        body: String,
    ) = MockResponse
        .Builder()
        .code(code)
        .addHeader("Content-Type", "application/json")
        .body(body)
        .build()

    private fun enqueueAppToken() = server.enqueue(json(200, """{"access_token":"app-token","token_type":"Bearer"}"""))

    /** Checks the app token request, then returns the account request that follows it. */
    private fun takeAccountRequest(): RecordedRequest {
        val tokenRequest = server.takeRequest()
        assertEquals("/atlantic/token", tokenRequest.url.encodedPath)
        assertEquals(
            "Basic Q3RfMUpWeVRtSUxYOEllZkE3YVVOQmpGblpVYToyRWNORHpfZHkzNDJVSnFvMlo3cFNKTnZVdjBh",
            tokenRequest.headers["Authorization"],
        )
        assertEquals("grant_type=client_credentials", tokenRequest.body?.utf8())
        return server.takeRequest()
    }

    @Test
    fun `requesting a code sends the address and the device language`() =
        runTest {
            enqueueAppToken()
            server.enqueue(MockResponse(code = 200))

            assertEquals(PasswordResetResult.Success(Unit), repository.requestCode("jane@example.com"))

            val request = takeAccountRequest()
            assertEquals("POST", request.method)
            assertEquals("/atlantic/magellan/accounts/reset-password", request.url.encodedPath)
            assertEquals("Bearer app-token", request.headers["Authorization"])
            assertEquals("GacomaWcfService.PasswordService.ResetPassword", request.headers["X-Operation-ID"])
            assertEquals("application/json; charset=utf-8", request.headers["Content-Type"])
            assertEquals("""{"userId":"jane@example.com","locale":"fr"}""", request.body?.utf8())
        }

    @Test
    fun `a valid code returns the reset token`() =
        runTest {
            enqueueAppToken()
            server.enqueue(json(200, """{"token":"reset-token","uuid":"uuid-1","extra":true}"""))

            val result = repository.validateCode("jane@example.com", "123456")

            assertEquals(PasswordResetResult.Success(ResetToken("reset-token", "uuid-1")), result)
            val request = takeAccountRequest()
            assertEquals("/atlantic/magellan/accounts/validate-code", request.url.encodedPath)
            assertEquals("GacomaWcfService.PasswordService.ValidateCode", request.headers["X-Operation-ID"])
            assertEquals("""{"userId":"jane@example.com","code":"123456"}""", request.body?.utf8())
        }

    @Test
    fun `updating the password sends the reset token and the new password`() =
        runTest {
            enqueueAppToken()
            server.enqueue(MockResponse(code = 204))

            val result = repository.updatePassword(ResetToken("reset-token", "uuid-1"), "n3w\"pass")

            assertEquals(PasswordResetResult.Success(Unit), result)
            val request = takeAccountRequest()
            assertEquals("/atlantic/magellan/accounts/update-password", request.url.encodedPath)
            assertEquals("GacomaWcfService.PasswordService.UpdatePassword", request.headers["X-Operation-ID"])
            assertEquals("""{"token":"reset-token","uuid":"uuid-1","password":"n3w\"pass"}""", request.body?.utf8())
        }

    @Test
    fun `a refused request is rejected`() =
        runTest {
            enqueueAppToken()
            server.enqueue(json(400, """{"error":"invalid code"}"""))

            assertEquals(
                PasswordResetResult.Failure(PasswordResetError.REJECTED),
                repository.validateCode("jane@example.com", "000000"),
            )
        }

    @Test
    fun `server failures and rate limiting mean the service is unavailable`() =
        runTest {
            listOf(500, 503, 429).forEach { code ->
                enqueueAppToken()
                server.enqueue(MockResponse(code = code))

                assertEquals(
                    PasswordResetResult.Failure(PasswordResetError.SERVICE_UNAVAILABLE),
                    repository.requestCode("jane@example.com"),
                )
            }
        }

    @Test
    fun `a refused app token means the service is unavailable`() =
        runTest {
            server.enqueue(json(401, """{"error":"invalid_client"}"""))

            assertEquals(
                PasswordResetResult.Failure(PasswordResetError.SERVICE_UNAVAILABLE),
                repository.requestCode("jane@example.com"),
            )
        }

    @Test
    fun `a code response without token means the service is unavailable`() =
        runTest {
            enqueueAppToken()
            server.enqueue(json(200, "{}"))

            assertEquals(
                PasswordResetResult.Failure(PasswordResetError.SERVICE_UNAVAILABLE),
                repository.validateCode("jane@example.com", "123456"),
            )
        }

    @Test
    fun `an unreachable server is a network error`() =
        runTest {
            server.close()

            assertEquals(
                PasswordResetResult.Failure(PasswordResetError.NETWORK),
                repository.requestCode("jane@example.com"),
            )
        }
}
