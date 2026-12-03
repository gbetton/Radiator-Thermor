package com.gbetton.radiator.feature.createaccount.data

import com.gbetton.radiator.core.network.AtlanticServerRule
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.util.Locale

class AtlanticAccountCreationRepositoryTest {
    @get:Rule
    val atlantic = AtlanticServerRule()
    private val server get() = atlantic.server
    private lateinit var repository: AtlanticAccountCreationRepository

    @Before
    fun setUp() {
        repository =
            AtlanticAccountCreationRepository(
                client = OkHttpClient(),
                atlanticApiUrl = atlantic.url,
                locale = { Locale.FRANCE },
                ioDispatcher = Dispatchers.Unconfined,
            )
    }

    /** The answers of a creation that goes through every step. */
    private fun enqueueSuccessfulCreation() {
        atlantic.enqueueAppToken()
        server.enqueue(atlantic.json(200, """{"existGacoma":false,"existSSO":false}"""))
        server.enqueue(atlantic.json(200, "true"))
        server.enqueue(atlantic.json(200, "1"))
        server.enqueue(atlantic.json(200, """{"access_token":"user-token","token_type":"Bearer"}"""))
        server.enqueue(MockResponse(code = 200))
    }

    private suspend fun create() = repository.createAccount("jane+radiator@example.com", "S3cret!pass")

    private fun RecordedRequest.assertAccountRequest(
        method: String,
        path: String,
        operationId: String,
    ) {
        assertEquals(method, this.method)
        assertEquals(path, url.encodedPath)
        assertEquals("Bearer app-token", headers["Authorization"])
        assertEquals(operationId, headers["X-Operation-ID"])
    }

    @Test
    fun `a new account is checked, created, then its terms of use accepted`() =
        runTest {
            enqueueSuccessfulCreation()

            assertEquals(AccountCreationResult.Success, create())

            val tokenRequest = server.takeRequest()
            assertEquals("/atlantic/token", tokenRequest.url.encodedPath)
            assertEquals("grant_type=client_credentials", tokenRequest.body?.utf8())

            val user = server.takeRequest()
            user.assertAccountRequest(
                "GET",
                "/atlantic/magellan/validations/user",
                "GacomaWcfService.ValidationService.IsUserValid",
            )
            assertEquals("jane+radiator@example.com", user.url.queryParameter("userId"))

            val password = server.takeRequest()
            password.assertAccountRequest(
                "POST",
                "/atlantic/magellan/validations/password",
                "GacomaWcfService.ValidationService.IsPasswordSecured",
            )
            assertEquals("""{"password":"S3cret!pass"}""", password.body?.utf8())

            val account = server.takeRequest()
            account.assertAccountRequest(
                "POST",
                "/atlantic/magellan/accounts",
                "GacomaWcfService.AccountService.CreateUserAccount",
            )
            assertEquals("application/json; charset=utf-8", account.headers["Content-Type"])
            assertEquals(
                """{"userId":"jane+radiator@example.com","emailAddress":"jane+radiator@example.com",""" +
                    """"password":"S3cret!pass","locale":"fr-FR","preferedBrand":2,"currency":101,""" +
                    """"phoneNumber":"","firstName":"","lastName":"","createSSOAccount":false}""",
                account.body?.utf8(),
            )

            val signIn = server.takeRequest()
            assertEquals("/atlantic/token", signIn.url.encodedPath)
            assertEquals(
                "grant_type=password&username=GA-PRIVATEPERSON%2Fjane%2Bradiator%40example.com&password=S3cret%21pass",
                signIn.body?.utf8(),
            )

            val terms = server.takeRequest()
            assertEquals("POST", terms.method)
            assertEquals("/atlantic/magellan/cgus/accept", terms.url.encodedPath)
            assertEquals("Bearer user-token", terms.headers["Authorization"])
            assertEquals("GacomaWcfService.AccountService.AcceptCGU", terms.headers["X-Operation-ID"])
            assertEquals("\"\"", terms.body?.utf8())
        }

    @Test
    fun `an address used by an account stops the creation`() =
        runTest {
            atlantic.enqueueAppToken()
            listOf(
                """{"existGacoma":true,"existSSO":false}""",
                """{"existGacoma":false,"existSSO":true}""",
            ).forEach { answer ->
                server.enqueue(atlantic.json(200, answer))

                assertEquals(AccountCreationResult.Failure(AccountCreationError.EMAIL_TAKEN), create())
            }
            // The app token, kept for the second attempt, and one address check per attempt.
            assertEquals(3, server.requestCount)
        }

    @Test
    fun `a password the server finds weak stops the creation`() =
        runTest {
            atlantic.enqueueAppToken()
            server.enqueue(atlantic.json(200, """{"existGacoma":false,"existSSO":false}"""))
            server.enqueue(atlantic.json(200, "false"))

            assertEquals(AccountCreationResult.Failure(AccountCreationError.WEAK_PASSWORD), create())
            assertEquals(3, server.requestCount)
        }

    @Test
    fun `unreadable checks do not stop the creation`() =
        runTest {
            atlantic.enqueueAppToken()
            server.enqueue(atlantic.json(200, "not json"))
            server.enqueue(atlantic.json(200, "{}"))
            server.enqueue(atlantic.json(200, "1"))
            server.enqueue(atlantic.json(200, """{"access_token":"user-token"}"""))
            server.enqueue(MockResponse(code = 200))

            assertEquals(AccountCreationResult.Success, create())
        }

    @Test
    fun `a refused creation is rejected`() =
        runTest {
            atlantic.enqueueAppToken()
            server.enqueue(atlantic.json(200, """{"existGacoma":false,"existSSO":false}"""))
            server.enqueue(atlantic.json(200, "true"))
            server.enqueue(atlantic.json(400, """{"error":"invalid"}"""))

            assertEquals(AccountCreationResult.Failure(AccountCreationError.REJECTED), create())
        }

    @Test
    fun `server failures and rate limiting mean the service is unavailable`() =
        runTest {
            atlantic.enqueueAppToken()
            listOf(500, 503, 429).forEach { code ->
                server.enqueue(MockResponse(code = code))

                assertEquals(AccountCreationResult.Failure(AccountCreationError.SERVICE_UNAVAILABLE), create())
            }
        }

    @Test
    fun `a refused app token means the service is unavailable`() =
        runTest {
            server.enqueue(atlantic.json(401, """{"error":"invalid_client"}"""))

            assertEquals(AccountCreationResult.Failure(AccountCreationError.SERVICE_UNAVAILABLE), create())
        }

    @Test
    fun `the account is created even when its terms of use cannot be accepted`() =
        runTest {
            atlantic.enqueueAppToken()
            server.enqueue(atlantic.json(200, """{"existGacoma":false,"existSSO":false}"""))
            server.enqueue(atlantic.json(200, "true"))
            server.enqueue(atlantic.json(200, "1"))
            server.enqueue(atlantic.json(400, """{"error":"invalid_grant"}"""))

            assertEquals(AccountCreationResult.Success, create())
            // No terms of use request without a user token.
            assertEquals(5, server.requestCount)
        }

    @Test
    fun `an unreachable server is a network error`() =
        runTest {
            server.close()

            assertEquals(AccountCreationResult.Failure(AccountCreationError.NETWORK), create())
        }
}
