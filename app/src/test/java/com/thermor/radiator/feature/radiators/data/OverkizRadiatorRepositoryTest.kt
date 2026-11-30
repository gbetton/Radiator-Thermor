package com.thermor.radiator.feature.radiators.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class OverkizRadiatorRepositoryTest {
    private val server = MockWebServer()
    private lateinit var repository: OverkizRadiatorRepository

    @Before
    fun setUp() {
        server.start()
        repository =
            OverkizRadiatorRepository(
                client = OkHttpClient(),
                overkizApiUrl = server.url("/overkiz/enduserAPI/"),
                ioDispatcher = Dispatchers.Unconfined,
            )
    }

    @After
    fun tearDown() {
        server.close()
    }

    private val oneRadiator =
        """
        [{"deviceURL":"io://g/1#1","label":"Radiateur 1","uiClass":"HeatingSystem","placeOID":"room-1",
          "states":[{"name":"core:OnOffState","value":"off"}],"available":true}]
        """

    @Test
    fun `radiators are read from setup devices with their room from setup places`() =
        runTest {
            server.enqueue(
                MockResponse(
                    code = 200,
                    body = """{"oid":"home","label":"Maison","subPlaces":[{"oid":"room-1","label":"Salon"}]}""",
                ),
            )
            server.enqueue(MockResponse(code = 200, body = oneRadiator))

            val result = repository.radiators()

            assertEquals("/overkiz/enduserAPI/setup/places", server.takeRequest().url.encodedPath)
            assertEquals("/overkiz/enduserAPI/setup/devices", server.takeRequest().url.encodedPath)
            assertEquals(
                RadiatorsResult.Success(
                    listOf(Radiator("io://g/1#1", "Radiateur 1", null, OperatingState.OFF, null, room = "Salon")),
                ),
                result,
            )
        }

    @Test
    fun `radiators are still listed with their device name when the rooms cannot be read`() =
        runTest {
            server.enqueue(MockResponse(code = 500))
            server.enqueue(MockResponse(code = 200, body = oneRadiator))

            assertEquals(
                RadiatorsResult.Success(listOf(Radiator("io://g/1#1", "Radiateur 1", null, OperatingState.OFF, null))),
                repository.radiators(),
            )
        }

    @Test
    fun `unauthorized means the session expired`() =
        runTest {
            server.enqueue(MockResponse(code = 401, body = """{"errorCode":"RESOURCE_ACCESS_DENIED"}"""))
            server.enqueue(MockResponse(code = 401, body = """{"errorCode":"RESOURCE_ACCESS_DENIED"}"""))

            assertEquals(RadiatorsResult.Failure(RadiatorsError.SESSION_EXPIRED), repository.radiators())
        }

    @Test
    fun `server errors and unreadable responses mean the service is unavailable`() =
        runTest {
            server.enqueue(MockResponse(code = 503))
            server.enqueue(MockResponse(code = 503))
            server.enqueue(MockResponse(code = 404))
            server.enqueue(MockResponse(code = 200, body = "<html>maintenance</html>"))

            assertEquals(RadiatorsResult.Failure(RadiatorsError.SERVICE_UNAVAILABLE), repository.radiators())
            assertEquals(RadiatorsResult.Failure(RadiatorsError.SERVICE_UNAVAILABLE), repository.radiators())
        }

    @Test
    fun `unreachable server is a network error`() =
        runTest {
            server.close()

            assertEquals(RadiatorsResult.Failure(RadiatorsError.NETWORK), repository.radiators())
        }
}
