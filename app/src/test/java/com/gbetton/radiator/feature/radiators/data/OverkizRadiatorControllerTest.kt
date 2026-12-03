package com.gbetton.radiator.feature.radiators.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.time.Duration.Companion.milliseconds

class OverkizRadiatorControllerTest {
    private val server = MockWebServer()
    private val requests = CopyOnWriteArrayList<RecordedRequest>()
    private lateinit var controller: OverkizRadiatorController

    private val radiator = "io://0809-4471-0997/378565#1"

    /** Responses by request path; fetch answers are consumed one by one, then stay empty. */
    private var registerResponse = MockResponse(code = 200, body = """{"id":"listener-1"}""")
    private var applyResponse = MockResponse(code = 200, body = """{"execId":"exec-1"}""")
    private val fetchAnswers = ArrayDeque<String>()

    @Before
    fun setUp() {
        server.dispatcher =
            object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    requests += request
                    val path = request.url.encodedPath.removePrefix("/overkiz/enduserAPI/")
                    return when (path) {
                        "events/register" -> {
                            registerResponse
                        }

                        "exec/apply" -> {
                            applyResponse
                        }

                        "events/listener-1/fetch" -> {
                            MockResponse(
                                code = 200,
                                body =
                                    fetchAnswers.removeFirstOrNull() ?: "[]",
                            )
                        }

                        "events/listener-1/unregister" -> {
                            MockResponse(code = 200)
                        }

                        else -> {
                            MockResponse(code = 404)
                        }
                    }
                }
            }
        server.start()
        controller =
            OverkizRadiatorController(
                client = OkHttpClient(),
                overkizApiUrl = server.url("/overkiz/enduserAPI/"),
                ioDispatcher = Dispatchers.Unconfined,
                pollInterval = 10.milliseconds,
                confirmationTimeout = 500.milliseconds,
            )
    }

    @After
    fun tearDown() {
        server.close()
    }

    private fun stateChanged(
        execId: String,
        state: String,
    ) = """{"name":"ExecutionStateChangedEvent","execId":"$execId","newState":"$state","oldState":"IN_PROGRESS"}"""

    private fun paths() = requests.map { it.url.encodedPath.removePrefix("/overkiz/enduserAPI/") }

    @Test
    fun `turning on sends the basic operating mode and succeeds once the execution completes`() =
        runTest {
            fetchAnswers += "[]"
            fetchAnswers +=
                """[{"name":"ExecutionRegisteredEvent","execId":"exec-1"},${stateChanged("exec-1", "COMPLETED")}]"""

            val result = controller.setPower(radiator, on = true)

            assertEquals(CommandResult.Success, result)
            assertEquals(
                listOf(
                    "events/register",
                    "exec/apply",
                    "events/listener-1/fetch",
                    "events/listener-1/fetch",
                    "events/listener-1/unregister",
                ),
                paths(),
            )
            val action =
                Json
                    .parseToJsonElement(checkNotNull(requests[1].body).utf8())
                    .jsonObject
                    .getValue("actions")
                    .jsonArray
                    .single()
                    .jsonObject
            assertEquals(radiator, action.getValue("deviceURL").jsonPrimitive.content)
            val command =
                action
                    .getValue("commands")
                    .jsonArray
                    .single()
                    .jsonObject
            assertEquals("setOperatingMode", command.getValue("name").jsonPrimitive.content)
            assertEquals(
                "basic",
                command
                    .getValue("parameters")
                    .jsonArray
                    .single()
                    .jsonPrimitive.content,
            )
        }

    @Test
    fun `turning off sends the standby operating mode`() =
        runTest {
            fetchAnswers += "[${stateChanged("exec-1", "COMPLETED")}]"

            assertEquals(CommandResult.Success, controller.setPower(radiator, on = false))

            assertTrue(checkNotNull(requests[1].body).utf8().contains(""""parameters":["standby"]"""))
        }

    @Test
    fun `setting the setpoint sends the target temperature as a number`() =
        runTest {
            fetchAnswers += "[${stateChanged("exec-1", "COMPLETED")}]"

            assertEquals(CommandResult.Success, controller.setSetpoint(radiator, 21.5))

            assertTrue(
                checkNotNull(requests[1].body).utf8().contains(""""name":"setTargetTemperature","parameters":[21.5]"""),
            )
        }

    @Test
    fun `a failed execution is rejected and events of other executions are ignored`() =
        runTest {
            fetchAnswers += "[${stateChanged("other-exec", "COMPLETED")}]"
            fetchAnswers += "[${stateChanged("exec-1", "FAILED")}]"

            assertEquals(CommandResult.Failure(CommandError.REJECTED), controller.setPower(radiator, on = true))
        }

    @Test
    fun `no outcome before the timeout means the command is unconfirmed, and the listener is released`() =
        runTest {
            assertEquals(CommandResult.Failure(CommandError.NO_CONFIRMATION), controller.setPower(radiator, on = true))

            assertEquals("events/listener-1/unregister", paths().last())
        }

    @Test
    fun `a refused command is rejected without waiting`() =
        runTest {
            applyResponse = MockResponse(code = 400, body = """{"error":"Invalid command"}""")

            assertEquals(CommandResult.Failure(CommandError.REJECTED), controller.setSetpoint(radiator, 40.0))

            assertEquals(listOf("events/register", "exec/apply", "events/listener-1/unregister"), paths())
        }

    @Test
    fun `an expired session is reported`() =
        runTest {
            registerResponse = MockResponse(code = 401)

            assertEquals(CommandResult.Failure(CommandError.SESSION_EXPIRED), controller.setPower(radiator, on = true))
        }

    @Test
    fun `an unreachable server means the command was not sent`() =
        runTest {
            server.close()

            assertEquals(CommandResult.Failure(CommandError.NETWORK), controller.setPower(radiator, on = true))
        }
}
