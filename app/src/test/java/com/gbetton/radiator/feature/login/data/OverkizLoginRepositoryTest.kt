package com.gbetton.radiator.feature.login.data

import com.gbetton.radiator.core.network.InMemoryCookieJar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class OverkizLoginRepositoryTest {
    private val server = MockWebServer()
    private val cookieJar = InMemoryCookieJar()
    private val client = OkHttpClient.Builder().cookieJar(cookieJar).build()
    private val tokenStore = AtlanticTokenStore()
    private lateinit var repository: OverkizLoginRepository

    private val credentials = Credentials(username = "jane@example.com", password = "s3cret&=")

    @Before
    fun setUp() {
        server.start()
        repository =
            OverkizLoginRepository(
                client = client,
                atlanticApiUrl = server.url("/atlantic/"),
                overkizApiUrl = server.url("/overkiz/enduserAPI/"),
                tokenStore = tokenStore,
                ioDispatcher = Dispatchers.Unconfined,
            )
    }

    @After
    fun tearDown() {
        server.close()
    }

    @Test
    fun `successful login sends the Cozytouch flow and keeps the session cookie`() =
        runTest {
            server.enqueue(json(200, """{"access_token":"token-123","token_type":"Bearer"}"""))
            server.enqueue(MockResponse(code = 200, body = "\"jwt-456\""))
            server.enqueue(
                MockResponse
                    .Builder()
                    .code(200)
                    .addHeader("Set-Cookie", "JSESSIONID=session-789; Path=/")
                    .body("""{"success":true,"roles":[{"name":"ENDUSER"}]}""")
                    .build(),
            )

            assertEquals(LoginResult.Success, repository.login(credentials))

            val tokenRequest = server.takeRequest()
            assertEquals("/atlantic/token", tokenRequest.url.encodedPath)
            assertEquals("POST", tokenRequest.method)
            assertEquals(
                "Basic Q3RfMUpWeVRtSUxYOEllZkE3YVVOQmpGblpVYToyRWNORHpfZHkzNDJVSnFvMlo3cFNKTnZVdjBh",
                tokenRequest.headers["Authorization"],
            )
            assertEquals(
                "grant_type=password&username=GA-PRIVATEPERSON%2Fjane%40example.com&password=s3cret%26%3D",
                tokenRequest.body?.utf8(),
            )

            val jwtRequest = server.takeRequest()
            assertEquals("/atlantic/magellan/accounts/jwt", jwtRequest.url.encodedPath)
            assertEquals("Bearer token-123", jwtRequest.headers["Authorization"])

            val loginRequest = server.takeRequest()
            assertEquals("/overkiz/enduserAPI/login", loginRequest.url.encodedPath)
            assertEquals("jwt=jwt-456", loginRequest.body?.utf8())

            val nextRequest = Request.Builder().url(server.url("/overkiz/enduserAPI/setup")).build()
            assertEquals("session-789", cookieJar.loadForRequest(nextRequest.url).single().value)
            assertEquals("token-123", tokenStore.token)
        }

    @Test
    fun `a failed login or a logout forgets the Atlantic token`() =
        runTest {
            tokenStore.token = "previous-token"
            server.enqueue(json(400, """{"error":"invalid_grant"}"""))

            repository.login(credentials)
            assertNull(tokenStore.token)

            tokenStore.token = "token-123"
            repository.logout()
            assertNull(tokenStore.token)
        }

    @Test
    fun `invalid grant is reported as invalid credentials`() =
        runTest {
            server.enqueue(json(400, """{"error":"invalid_grant","error_description":"Bad credentials"}"""))

            assertFailure(LoginError.INVALID_CREDENTIALS)
            assertEquals(1, server.requestCount)
        }

    @Test
    fun `token endpoint server error is reported as service unavailable`() =
        runTest {
            server.enqueue(MockResponse(code = 503))

            assertFailure(LoginError.SERVICE_UNAVAILABLE)
        }

    @Test
    fun `token response without access token is reported as service unavailable`() =
        runTest {
            server.enqueue(json(200, """{"unexpected":true}"""))

            assertFailure(LoginError.SERVICE_UNAVAILABLE)
        }

    @Test
    fun `rate limiting is reported as too many requests`() =
        runTest {
            server.enqueue(MockResponse(code = 429))

            assertFailure(LoginError.TOO_MANY_REQUESTS)
        }

    @Test
    fun `empty JWT is reported as service unavailable`() =
        runTest {
            server.enqueue(json(200, """{"access_token":"token-123"}"""))
            server.enqueue(MockResponse(code = 200, body = ""))

            assertFailure(LoginError.SERVICE_UNAVAILABLE)
        }

    @Test
    fun `Overkiz login refused is reported as invalid credentials`() =
        runTest {
            enqueueAtlanticSuccess()
            server.enqueue(json(401, """{"errorCode":"AUTHENTICATION_ERROR","error":"Bad credentials"}"""))

            assertFailure(LoginError.INVALID_CREDENTIALS)
        }

    @Test
    fun `Overkiz login without success flag is reported as invalid credentials`() =
        runTest {
            enqueueAtlanticSuccess()
            server.enqueue(json(200, """{"success":false}"""))

            assertFailure(LoginError.INVALID_CREDENTIALS)
        }

    @Test
    fun `Overkiz too many requests message is reported as too many requests`() =
        runTest {
            enqueueAtlanticSuccess()
            server.enqueue(
                json(400, """{"errorCode":"AUTHENTICATION_ERROR","error":"Too many requests, try again later"}"""),
            )

            assertFailure(LoginError.TOO_MANY_REQUESTS)
        }

    @Test
    fun `Overkiz maintenance is reported as service unavailable`() =
        runTest {
            enqueueAtlanticSuccess()
            server.enqueue(json(401, """{"errorCode":"MAINTENANCE","error":"Server is down for maintenance"}"""))

            assertFailure(LoginError.SERVICE_UNAVAILABLE)
        }

    @Test
    fun `unreachable server is reported as a network error`() =
        runTest {
            server.close()

            assertFailure(LoginError.NETWORK)
        }

    private suspend fun assertFailure(expected: LoginError) {
        assertEquals(LoginResult.Failure(expected), repository.login(credentials))
    }

    private fun enqueueAtlanticSuccess() {
        server.enqueue(json(200, """{"access_token":"token-123","token_type":"Bearer"}"""))
        server.enqueue(MockResponse(code = 200, body = "\"jwt-456\""))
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
}
