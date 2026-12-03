package com.gbetton.radiator.feature.settings.data

import com.gbetton.radiator.core.network.AtlanticServerRule
import com.gbetton.radiator.feature.login.data.AtlanticTokenStore
import com.gbetton.radiator.feature.login.data.CredentialStore
import com.gbetton.radiator.feature.login.data.Credentials
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.RecordedRequest
import mockwebserver3.SocketEffect
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class AtlanticRadiatorRemovalTest {
    @get:Rule
    val atlantic = AtlanticServerRule()
    private val server get() = atlantic.server
    private val tokenStore = AtlanticTokenStore().apply { token = "user-token" }
    private val credentialStore = FakeCredentialStore()

    private fun removal() =
        AtlanticRadiatorRemoval(
            client = OkHttpClient(),
            tokenStore = tokenStore,
            credentialStore = credentialStore,
            atlanticApiUrl = atlantic.url,
            ioDispatcher = Dispatchers.Unconfined,
        )

    private fun enqueueGatewayAndDevices() {
        server.enqueue(atlantic.json(200, """[{"id":7,"setupId":3,"serialNumber":"1234"}]"""))
        server.enqueue(
            atlantic.json(
                200,
                """[{"deviceId":11,"deviceUrl":"io://1234-5678-9012/111#1","zoneId":5,"name":"Salon"},""" +
                    """{"deviceId":12,"deviceUrl":"io://1234-5678-9012/111#2","masterDeviceId":11},""" +
                    """{"deviceId":21,"deviceUrl":"io://1234-5678-9012/222#1","zoneId":6}]""",
            ),
        )
    }

    private fun RecordedRequest.assertCall(
        method: String,
        path: String,
        operationId: String,
    ) {
        assertEquals(method, this.method)
        assertEquals(path, url.encodedPath)
        assertEquals("Bearer user-token", headers["Authorization"])
        assertEquals(operationId, headers["X-Operation-ID"])
    }

    @Test
    fun `the sensor then the radiator are deleted, then its zone left empty`() =
        runTest {
            enqueueGatewayAndDevices()
            server.enqueue(MockResponse(code = 204))
            server.enqueue(MockResponse(code = 204))
            server.enqueue(
                atlantic.json(200, """[{"id":5,"name":"Salon","numberOfDevices":0},{"id":6,"numberOfDevices":1}]"""),
            )
            server.enqueue(MockResponse(code = 204))

            assertEquals(RemovalResult.Success, removal().remove("io://1234-5678-9012/111#1"))

            server.takeRequest().assertCall(
                "GET",
                "/atlantic/magellan/gateways/",
                "GacomaWcfService.GatewayService.GetGateways",
            )
            val devices = server.takeRequest()
            devices.assertCall(
                "GET",
                "/atlantic/magellan/devices/",
                "GacomaWcfService.DeviceService.GetAllLinkedToGatewayId",
            )
            assertEquals("7", devices.url.queryParameter("gatewayId"))
            server
                .takeRequest()
                .assertCall(
                    "DELETE",
                    "/atlantic/magellan/cozytouch/devices/12",
                    "GacomaWcfService.DeviceService.DeleteDevice",
                )
            server
                .takeRequest()
                .assertCall(
                    "DELETE",
                    "/atlantic/magellan/cozytouch/devices/11",
                    "GacomaWcfService.DeviceService.DeleteDevice",
                )
            val zones = server.takeRequest()
            zones.assertCall("GET", "/atlantic/magellan/zones/", "GacomaWcfService.ZoneService.GetZoneFromSetup")
            assertEquals("3", zones.url.queryParameter("setupId"))
            server.takeRequest().assertCall(
                "DELETE",
                "/atlantic/magellan/zones/5",
                "GacomaWcfService.ZoneService.DeleteZone",
            )
        }

    @Test
    fun `a zone with devices left is kept`() =
        runTest {
            enqueueGatewayAndDevices()
            server.enqueue(MockResponse(code = 204))
            server.enqueue(MockResponse(code = 204))
            server.enqueue(atlantic.json(200, """[{"id":5,"numberOfDevices":2}]"""))

            assertEquals(RemovalResult.Success, removal().remove("io://1234-5678-9012/111#1"))
            assertEquals(5, server.requestCount)
        }

    @Test
    fun `a network failure while cleaning the zone still counts as removed`() =
        runTest {
            enqueueGatewayAndDevices()
            server.enqueue(MockResponse(code = 204))
            server.enqueue(MockResponse(code = 204))
            server.enqueue(MockResponse.Builder().onResponseStart(SocketEffect.ShutdownConnection).build())

            assertEquals(RemovalResult.Success, removal().remove("io://1234-5678-9012/111#1"))
        }

    @Test
    fun `a device listed without the radiator suffix is found by its base URL`() =
        runTest {
            server.enqueue(atlantic.json(200, """[{"id":7}]"""))
            server.enqueue(atlantic.json(200, """[{"deviceId":31,"deviceUrl":"io://1234-5678-9012/333"}]"""))
            server.enqueue(MockResponse(code = 204))

            assertEquals(RemovalResult.Success, removal().remove("io://1234-5678-9012/333#1"))
            server.takeRequest()
            server.takeRequest()
            assertEquals("/atlantic/magellan/cozytouch/devices/31", server.takeRequest().url.encodedPath)
        }

    @Test
    fun `a radiator missing from every bridge is not found`() =
        runTest {
            enqueueGatewayAndDevices()

            assertEquals(RemovalResult.Failure(RemovalError.NOT_FOUND), removal().remove("io://other/1#1"))
            assertEquals(2, server.requestCount)
        }

    @Test
    fun `an expired token is renewed with the remembered credentials`() =
        runTest {
            credentialStore.saved = Credentials("jane@example.com", "s3cret")
            server.enqueue(MockResponse(code = 401))
            server.enqueue(atlantic.json(200, """{"access_token":"new-token"}"""))
            server.enqueue(atlantic.json(200, "[]"))

            assertEquals(RemovalResult.Failure(RemovalError.NOT_FOUND), removal().remove("io://1234-5678-9012/111#1"))

            server.takeRequest()
            val signIn = server.takeRequest()
            assertEquals("/atlantic/token", signIn.url.encodedPath)
            assertEquals(
                "grant_type=password&username=GA-PRIVATEPERSON%2Fjane%40example.com&password=s3cret",
                signIn.body?.utf8(),
            )
            assertEquals("Bearer new-token", server.takeRequest().headers["Authorization"])
            assertEquals("new-token", tokenStore.token)
        }

    @Test
    fun `an expired token without remembered credentials means the session expired`() =
        runTest {
            server.enqueue(MockResponse(code = 401))

            assertEquals(RemovalResult.Failure(RemovalError.SESSION_EXPIRED), removal().remove("io://1/1#1"))
        }

    @Test
    fun `a failed sensor deletion keeps the radiator, to remove it again`() =
        runTest {
            enqueueGatewayAndDevices()
            server.enqueue(MockResponse(code = 503))

            assertEquals(
                RemovalResult.Failure(RemovalError.SERVICE_UNAVAILABLE),
                removal().remove("io://1234-5678-9012/111#1"),
            )
            server.takeRequest()
            server.takeRequest()
            assertEquals("/atlantic/magellan/cozytouch/devices/12", server.takeRequest().url.encodedPath)
            // The radiator itself was not deleted.
            assertEquals(3, server.requestCount)
        }

    @Test
    fun `a refused deletion is rejected`() =
        runTest {
            enqueueGatewayAndDevices()
            server.enqueue(atlantic.json(400, """{"error":"cannot delete"}"""))

            assertEquals(RemovalResult.Failure(RemovalError.REJECTED), removal().remove("io://1234-5678-9012/111#1"))
        }

    @Test
    fun `server failures mean the service is unavailable`() =
        runTest {
            server.enqueue(MockResponse(code = 503))

            assertEquals(RemovalResult.Failure(RemovalError.SERVICE_UNAVAILABLE), removal().remove("io://1/1#1"))
        }

    @Test
    fun `an unreachable server is a network error`() =
        runTest {
            server.close()

            assertEquals(RemovalResult.Failure(RemovalError.NETWORK), removal().remove("io://1/1#1"))
        }

    private class FakeCredentialStore : CredentialStore {
        var saved: Credentials? = null

        override fun load() = saved

        override fun save(credentials: Credentials) {
            saved = credentials
        }

        override fun clear() {
            saved = null
        }
    }
}
