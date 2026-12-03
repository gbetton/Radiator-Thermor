package com.gbetton.radiator.feature.addbridge.data

import com.gbetton.radiator.core.network.AtlanticServerRule
import com.gbetton.radiator.core.network.assertAtlanticCall
import com.gbetton.radiator.feature.login.data.AtlanticTokenStore
import com.gbetton.radiator.feature.login.data.AtlanticUserClient
import com.gbetton.radiator.feature.login.data.FakeCredentialStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import kotlin.time.Duration.Companion.seconds

class AtlanticBridgePairingTest {
    @get:Rule
    val atlantic = AtlanticServerRule()
    private val server get() = atlantic.server
    private val tokenStore = AtlanticTokenStore().apply { token = "user-token" }

    private fun pairing() =
        AtlanticBridgePairing(
            userClient = AtlanticUserClient(OkHttpClient(), tokenStore, FakeCredentialStore(), atlantic.url),
            homeName = "Maison",
            polling = AtlanticBridgePairing.Polling(interval = 2.seconds, timeout = 6.seconds, sleep = {}),
            ioDispatcher = Dispatchers.Unconfined,
        )

    @Test
    fun `the account has a bridge when Atlantic lists one attached to a home`() =
        runTest {
            server.enqueue(atlantic.json(200, """[{"id":7,"serialNumber":"1234","setupId":3}]"""))
            server.enqueue(atlantic.json(200, """[{"id":7,"serialNumber":"1234"}]"""))
            server.enqueue(atlantic.json(200, "[]"))

            assertEquals(BridgeResult.Success(true), pairing().hasBridge())
            assertEquals(BridgeResult.Success(false), pairing().hasBridge())
            assertEquals(BridgeResult.Success(false), pairing().hasBridge())
            server.takeRequest().assertAtlanticCall(
                "GET",
                "/atlantic/magellan/gateways/",
                "GacomaWcfService.GatewayService.GetGateways",
            )
        }

    @Test
    fun `a bridge is registered, then attached to the existing home`() =
        runTest {
            server.enqueue(atlantic.json(200, "[]"))
            server.enqueue(atlantic.json(200, "7"))
            server.enqueue(atlantic.json(200, """[{"id":3,"name":"Maison"}]"""))
            server.enqueue(atlantic.json(200, "42"))
            server.enqueue(atlantic.json(200, """{"id":42,"state":2}"""))
            server.enqueue(atlantic.json(200, """{"id":42,"state":3}"""))

            assertEquals(BridgeResult.Success(Unit), pairing().addBridge("123456789012"))

            server.takeRequest().assertAtlanticCall(
                "GET",
                "/atlantic/magellan/gateways/",
                "GacomaWcfService.GatewayService.GetGateways",
            )
            val gateway = server.takeRequest()
            gateway.assertAtlanticCall(
                "POST",
                "/atlantic/magellan/gateways",
                "GacomaWcfService.GatewayService.CreateGateway",
            )
            assertEquals("""{"serialNumber":"1234-5678-9012"}""", gateway.body?.utf8())
            server
                .takeRequest()
                .assertAtlanticCall(
                    "GET",
                    "/atlantic/magellan/cozytouch/setupviewv2",
                    "GacomaWcfService.ViewService.GetSetupView",
                )
            val attach = server.takeRequest()
            attach.assertAtlanticCall(
                "POST",
                "/atlantic/magellan/executions/setups/3/attach-gateway",
                "GacomaWcfService.SetupService.StartAttachGatewayExecution",
            )
            assertEquals("""{"gatewayId":7}""", attach.body?.utf8())
            server.takeRequest().assertAtlanticCall(
                "GET",
                "/atlantic/magellan/executions/42",
                "GacomaWcfService.ExecutionService.GetState",
            )
        }

    @Test
    fun `an account without a home gets a minimal one`() =
        runTest {
            server.enqueue(atlantic.json(200, "[]"))
            server.enqueue(atlantic.json(200, "7"))
            server.enqueue(atlantic.json(200, "[]"))
            server.enqueue(atlantic.json(200, """{"setupId":5}"""))
            server.enqueue(atlantic.json(200, "42"))
            server.enqueue(atlantic.json(200, """{"state":"DONE"}"""))

            assertEquals(BridgeResult.Success(Unit), pairing().addBridge("123456789012"))

            repeat(3) { server.takeRequest() }
            val home = server.takeRequest()
            home.assertAtlanticCall(
                "POST",
                "/atlantic/magellan/v2/setups",
                "GacomaWcfService.SetupsService.CreateUserSetup",
            )
            assertEquals(
                """{"name":"Maison","address":{"country":"FR"},"currency":"EUR","type":0,"setupBuildingDate":0,""" +
                    """"mainHeatingEnergy":1,"mainDHWEnergy":0}""",
                home.body?.utf8(),
            )
            assertEquals("/atlantic/magellan/executions/setups/5/attach-gateway", server.takeRequest().url.encodedPath)
        }

    @Test
    fun `a refused PIN is rejected`() =
        runTest {
            server.enqueue(atlantic.json(200, "[]"))
            server.enqueue(atlantic.json(400, """{"error":"unknown gateway"}"""))

            assertEquals(BridgeResult.Failure(BridgeError.REJECTED), pairing().addBridge("123456789012"))
        }

    @Test
    fun `a failed attachment is reported`() =
        runTest {
            server.enqueue(atlantic.json(200, "[]"))
            server.enqueue(atlantic.json(200, "7"))
            server.enqueue(atlantic.json(200, """[{"id":3}]"""))
            server.enqueue(atlantic.json(200, "42"))
            server.enqueue(atlantic.json(200, """{"state":4}"""))

            assertEquals(BridgeResult.Failure(BridgeError.FAILED), pairing().addBridge("123456789012"))
        }

    @Test
    fun `an attachment still running after the timeout is reported`() =
        runTest {
            server.enqueue(atlantic.json(200, "[]"))
            server.enqueue(atlantic.json(200, "7"))
            server.enqueue(atlantic.json(200, """[{"id":3}]"""))
            server.enqueue(atlantic.json(200, "42"))
            repeat(3) { server.enqueue(atlantic.json(200, """{"state":"IN_PROGRESS"}""")) }

            assertEquals(BridgeResult.Failure(BridgeError.TIMEOUT), pairing().addBridge("123456789012"))
            // Three polls: the timeout of 6 seconds divided by the interval of 2.
            assertEquals(7, server.requestCount)
        }

    @Test
    fun `a new attempt reuses the bridge registered by a failed one`() =
        runTest {
            server.enqueue(
                atlantic.json(200, """[{"id":7,"serialNumber":"1234-5678-9012"},{"id":8,"serialNumber":"other"}]"""),
            )
            server.enqueue(atlantic.json(200, """[{"id":3}]"""))
            server.enqueue(atlantic.json(200, "42"))
            server.enqueue(atlantic.json(200, """{"state":3}"""))

            assertEquals(BridgeResult.Success(Unit), pairing().addBridge("123456789012"))

            server.takeRequest()
            server
                .takeRequest()
                .assertAtlanticCall(
                    "GET",
                    "/atlantic/magellan/cozytouch/setupviewv2",
                    "GacomaWcfService.ViewService.GetSetupView",
                )
            assertEquals("""{"gatewayId":7}""", server.takeRequest().body?.utf8())
        }

    @Test
    fun `a new attempt after a timeout succeeds when the bridge got attached after all`() =
        runTest {
            server.enqueue(atlantic.json(200, """[{"id":7,"serialNumber":"1234-5678-9012","setupId":3}]"""))

            assertEquals(BridgeResult.Success(Unit), pairing().addBridge("123456789012"))
            // Nothing is registered nor attached again.
            assertEquals(1, server.requestCount)
        }

    @Test
    fun `an expired session without remembered credentials is reported`() =
        runTest {
            server.enqueue(MockResponse(code = 401))

            assertEquals(BridgeResult.Failure(BridgeError.SESSION_EXPIRED), pairing().hasBridge())
        }

    @Test
    fun `server failures mean the service is unavailable`() =
        runTest {
            server.enqueue(MockResponse(code = 503))

            assertEquals(BridgeResult.Failure(BridgeError.SERVICE_UNAVAILABLE), pairing().addBridge("123456789012"))
        }

    @Test
    fun `an unreachable server is a network error`() =
        runTest {
            server.close()

            assertEquals(BridgeResult.Failure(BridgeError.NETWORK), pairing().hasBridge())
        }
}
