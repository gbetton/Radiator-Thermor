package com.gbetton.radiator.feature.addradiator.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.time.Duration.Companion.milliseconds

/** Pairs against a fake Overkiz that answers like the real one did for the Cozytouch app. */
class OverkizRadiatorPairingTest {
    private val server = MockWebServer()
    private val requests = CopyOnWriteArrayList<RecordedRequest>()
    private lateinit var pairing: OverkizRadiatorPairing

    private val gateway = "0809-4471-0997"
    private val salonRadiator =
        """{"deviceURL":"io://$gateway/111111#1","uiClass":"HeatingSystem","placeOID":"salon"}"""
    private val newRadiator = """{"deviceURL":"io://$gateway/222222#1","uiClass":"HeatingSystem"}"""
    private val newSensor = """{"deviceURL":"io://$gateway/222222#2","uiClass":"TemperatureSensor"}"""
    private val places =
        """
        {"oid":"home","label":"Maison","subPlaces":[
          {"oid":"salon","label":"Salon"},
          {"oid":"etage","label":"Étage","subPlaces":[{"oid":"chambre","label":"Chambre"}]}
        ]}
        """.trimIndent()

    /** What the fake Overkiz answers. */
    private var gateways = """[{"gatewayId":"$gateway"}]"""
    private var devicesAfterDiscovery = listOf(salonRadiator, newRadiator, newSensor)
    private var failures = mapOf<String, String?>()

    private var unregisterCode = 200

    /** Called when the places are read, the last step of a search. */
    private var onPlaces: () -> Unit = {}

    /** Executions that never report their end. */
    private var neverEnding = setOf<String>()
    private var unauthorized = false
    private var discovered = false
    private var lastExecution: String? = null

    @Before
    fun setUp() {
        server.dispatcher =
            object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    requests += request
                    if (unauthorized) return MockResponse(code = 401)
                    val path = request.url.encodedPath.removePrefix("/api/")
                    return when {
                        path == "setup/gateways" -> ok(gateways)
                        path == "setup/devices" -> ok(devices())
                        path == "setup/places" -> ok(places).also { onPlaces() }
                        path == "setup/places/home/subPlaces" -> ok("""{"oid":"new-room"}""")
                        path == "setup/places/new-room" -> ok("")
                        path.startsWith("setup/devices/") -> ok("")
                        path == "events/register" -> ok("""{"id":"listener"}""")
                        path == "events/listener/fetch" -> ok(events())
                        path == "events/listener/unregister" -> MockResponse(code = unregisterCode)
                        path.startsWith("config/$gateway/io/") -> startExecution(path.substringAfter("/io/"))
                        else -> MockResponse(code = 404)
                    }
                }
            }
        server.start()
        pairing =
            OverkizRadiatorPairing(
                client = OkHttpClient(),
                overkizApiUrl = server.url("/api/"),
                ioDispatcher = Dispatchers.Unconfined,
                pollInterval = 10.milliseconds,
                executionTimeout = 500.milliseconds,
                newDeviceTimeout = 200.milliseconds,
            )
    }

    @After
    fun tearDown() {
        server.close()
    }

    private fun ok(body: String) = MockResponse(code = 200, body = body)

    private fun devices() =
        (if (discovered) devicesAfterDiscovery else listOf(salonRadiator)).joinToString(",", "[", "]")

    private fun startExecution(step: String): MockResponse {
        if (step == "discover/inSystem") discovered = true
        lastExecution = step
        return ok("""{"execId":"exec-$step"}""")
    }

    /** The end of the last execution started, failed if [failures] says so. */
    private fun events(): String {
        val step = lastExecution?.takeIf { it !in neverEnding } ?: return "[]"
        val state = if (step in failures) "FAILED" else "COMPLETED"
        val failureType = failures[step]?.let { ""","failureType":"$it"""" }.orEmpty()
        return """[{"name":"ExecutionStateChangedEvent","execId":"exec-$step","newState":"$state"$failureType}]"""
    }

    private fun paths() = requests.map { it.url.encodedPath.removePrefix("/api/") }

    private fun request(path: String) = requests.single { it.url.encodedPath == "/api/$path" }

    private fun reverted() = "config/$gateway/io/revertToCurrentKey" in paths()

    private val found =
        FoundRadiator(
            gatewayId = gateway,
            deviceUrls = listOf("io://$gateway/222222#1", "io://$gateway/222222#2"),
            homeOid = "home",
            freeRooms = emptyList(),
        )

    @Test
    fun `the search sends the key, discovers the radiator and lists the rooms without an io radiator`() =
        runTest {
            val result = pairing.search()

            assertEquals(
                PairingResult.Success(
                    FoundRadiator(
                        gatewayId = gateway,
                        deviceUrls = listOf("io://$gateway/222222#1", "io://$gateway/222222#2"),
                        homeOid = "home",
                        freeRooms = listOf(Room("etage", "Étage"), Room("chambre", "Chambre")),
                    ),
                ),
                result,
            )
            val propagate = request("config/$gateway/io/propagateTransferKey")
            assertEquals("POST", propagate.method)
            assertEquals("""{"saveMasterNode":true,"propagate":false}""", propagate.body?.utf8())
            assertTrue("config/$gateway/io/discover/inSystem" in paths())
            assertFalse(reverted())
        }

    @Test
    fun `the room the radiator found is already in is still offered`() =
        runTest {
            devicesAfterDiscovery =
                listOf(
                    salonRadiator,
                    """{"deviceURL":"io://$gateway/222222#1","uiClass":"HeatingSystem","placeOID":"chambre"}""",
                )

            val rooms = (pairing.search() as PairingResult.Success).value.freeRooms

            assertEquals(listOf(Room("etage", "Étage"), Room("chambre", "Chambre")), rooms)
        }

    @Test
    fun `a listener that cannot be unregistered does not fail the pairing`() =
        runTest {
            unregisterCode = 400

            assertTrue(pairing.search() is PairingResult.Success)
            assertTrue(pairing.add(found, RoomChoice.Existing("chambre")) is PairingResult.Success)
            assertFalse(reverted())
        }

    @Test
    fun `an account without a bridge is told so`() =
        runTest {
            gateways = "[]"

            assertEquals(PairingResult.Failure(PairingError.NO_BRIDGE), pairing.search())
        }

    @Test
    fun `several radiators in connection mode at once must be added one by one`() =
        runTest {
            failures = mapOf("propagateTransferKey" to "TRANFER_KEY_MULTI_REMOTE_CONTROLLER")

            assertEquals(PairingResult.Failure(PairingError.SEVERAL_RADIATORS), pairing.search())
            assertTrue("a failed key transfer reverts too", reverted())
        }

    @Test
    fun `a key transfer that never ends is reported as not found, and the bridge goes back to its key`() =
        runTest {
            neverEnding = setOf("propagateTransferKey")

            assertEquals(PairingResult.Failure(PairingError.NOT_FOUND), pairing.search())
            assertTrue(reverted())
        }

    @Test
    fun `a key that never reaches the radiator fails the addition rather than saying it was not found`() =
        runTest {
            neverEnding = setOf("sendIOKeyToDevices")

            assertEquals(PairingResult.Failure(PairingError.FAILED), pairing.add(found, RoomChoice.Existing("chambre")))
        }

    @Test
    fun `no new device means the radiator was not found, and the bridge goes back to its key`() =
        runTest {
            devicesAfterDiscovery = listOf(salonRadiator)

            assertEquals(PairingResult.Failure(PairingError.NOT_FOUND), pairing.search())
            assertTrue(reverted())
        }

    @Test
    fun `a device that is not an io radiator is not supported`() =
        runTest {
            devicesAfterDiscovery =
                listOf(salonRadiator, """{"deviceURL":"io://$gateway/333333#1","uiClass":"Light"}""")

            assertEquals(PairingResult.Failure(PairingError.UNSUPPORTED), pairing.search())
            assertTrue(reverted())
        }

    @Test
    fun `an expired session is reported`() =
        runTest {
            unauthorized = true

            assertEquals(PairingResult.Failure(PairingError.SESSION_EXPIRED), pairing.search())
        }

    @Test
    fun `adding to an existing room relocates the radiator and its sensor, then gives them the system key`() =
        runTest {
            val result = pairing.add(found, RoomChoice.Existing("chambre"))

            assertEquals(PairingResult.Success(Unit), result)
            val relocations = requests.filter { it.method == "PUT" }.map { it.url.encodedPath }
            assertEquals(
                listOf(
                    "/api/setup/devices/io:%2F%2F$gateway%2F222222%231/relocate/chambre",
                    "/api/setup/devices/io:%2F%2F$gateway%2F222222%232/relocate/chambre",
                ),
                relocations,
            )
            assertEquals("""["222222"]""", request("config/$gateway/io/sendIOKeyToDevices").body?.utf8())
            assertFalse(reverted())
        }

    @Test
    fun `adding to a new room creates it first`() =
        runTest {
            val result = pairing.add(found, RoomChoice.New("Bureau"))

            assertEquals(PairingResult.Success(Unit), result)
            assertEquals("""{"label":"Bureau","type":29}""", request("setup/places/home/subPlaces").body?.utf8())
            assertTrue(requests.any { it.method == "PUT" && it.url.encodedPath.endsWith("/relocate/new-room") })
        }

    @Test
    fun `a failed key transfer fails the addition and puts the bridge back on its key`() =
        runTest {
            failures = mapOf("sendIOKeyToDevices" to null)

            assertEquals(PairingResult.Failure(PairingError.FAILED), pairing.add(found, RoomChoice.Existing("chambre")))
            assertTrue(reverted())
        }

    @Test
    fun `a failed addition to a new room deletes the room it created`() =
        runTest {
            failures = mapOf("sendIOKeyToDevices" to null)

            assertEquals(PairingResult.Failure(PairingError.FAILED), pairing.add(found, RoomChoice.New("Bureau")))
            assertTrue(requests.any { it.method == "DELETE" && it.url.encodedPath == "/api/setup/places/new-room" })
            assertTrue(reverted())
        }

    @Test
    fun `a failed addition to an existing room deletes no room`() =
        runTest {
            failures = mapOf("sendIOKeyToDevices" to null)

            pairing.add(found, RoomChoice.Existing("chambre"))

            assertTrue(requests.none { it.method == "DELETE" })
        }

    @Test
    fun `a search cancelled as it ends still puts the bridge back on its key`() =
        runTest {
            val search = launch { pairing.search() }
            onPlaces = { search.cancel() }

            search.join()

            assertTrue(reverted())
        }

    @Test
    fun `abandoning a radiator found puts the bridge back on its key`() =
        runTest {
            pairing.abandon(found)

            assertTrue(reverted())
        }
}
