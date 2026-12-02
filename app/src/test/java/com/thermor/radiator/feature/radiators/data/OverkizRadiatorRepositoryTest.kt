package com.thermor.radiator.feature.radiators.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class OverkizRadiatorRepositoryTest {
    private val server = MockWebServer()
    private lateinit var repository: OverkizRadiatorRepository

    /** Responses by endpoint: the rooms and the devices are read in parallel, in no fixed order. */
    private val places = ArrayDeque<MockResponse>()
    private val devices = ArrayDeque<MockResponse>()

    @Before
    fun setUp() {
        server.dispatcher =
            object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val queue = if (request.url.encodedPath.endsWith("setup/places")) places else devices
                    return queue.removeFirstOrNull() ?: MockResponse(code = 404)
                }
            }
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
            places +=
                MockResponse(
                    code = 200,
                    body = """{"oid":"home","label":"Maison","subPlaces":[{"oid":"room-1","label":"Salon"}]}""",
                )
            devices += MockResponse(code = 200, body = oneRadiator)

            val result = repository.radiators()

            assertEquals(
                setOf("/overkiz/enduserAPI/setup/places", "/overkiz/enduserAPI/setup/devices"),
                setOf(server.takeRequest().url.encodedPath, server.takeRequest().url.encodedPath),
            )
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
            places += MockResponse(code = 500)
            devices += MockResponse(code = 200, body = oneRadiator)

            assertEquals(
                RadiatorsResult.Success(listOf(Radiator("io://g/1#1", "Radiateur 1", null, OperatingState.OFF, null))),
                repository.radiators(),
            )
        }

    @Test
    fun `unauthorized means the session expired`() =
        runTest {
            places += MockResponse(code = 401, body = """{"errorCode":"RESOURCE_ACCESS_DENIED"}""")
            devices += MockResponse(code = 401, body = """{"errorCode":"RESOURCE_ACCESS_DENIED"}""")

            assertEquals(RadiatorsResult.Failure(RadiatorsError.SESSION_EXPIRED), repository.radiators())
        }

    @Test
    fun `server errors and unreadable responses mean the service is unavailable`() =
        runTest {
            places += MockResponse(code = 503)
            devices += MockResponse(code = 503)
            places += MockResponse(code = 404)
            devices += MockResponse(code = 200, body = "<html>maintenance</html>")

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
