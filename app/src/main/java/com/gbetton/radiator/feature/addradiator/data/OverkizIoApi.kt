package com.gbetton.radiator.feature.addradiator.data

import com.gbetton.radiator.core.network.parseOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * The io configuration calls of the bridge, as the Cozytouch app makes them, and the events that tell
 * how they end. Each call starts an execution and returns its id.
 */
internal class OverkizIoApi(
    private val http: OverkizHttp,
) {
    fun registerListener(): String = http.send(http.post("events/register")) { it.parseOrNull<ListenerResponse>()?.id }

    fun fetchEvents(listenerId: String): List<OverkizEvent> =
        http.send(http.post("events/$listenerId/fetch")) { it.parseOrNull<List<OverkizEvent>>() }

    fun unregisterListener(listenerId: String) {
        http.sendOrNull(http.post("events/$listenerId/unregister")) { }
    }

    /** Sends the bridge's key to the radiator showing its connection screen. */
    fun propagateTransferKey(gatewayId: String): String =
        startExecution(
            "config/$gatewayId/io/propagateTransferKey",
            buildJsonObject {
                put("saveMasterNode", true)
                put("propagate", false)
            }.toString(),
        )

    /** Looks for the devices that received the bridge's key. */
    fun discoverInSystem(gatewayId: String): String = startExecution("config/$gatewayId/io/discover/inSystem")

    /** Gives the system key to the devices at these io addresses. */
    fun sendIoKeyToDevices(
        gatewayId: String,
        addresses: List<String>,
    ): String =
        startExecution(
            "config/$gatewayId/io/sendIOKeyToDevices",
            JsonArray(addresses.map(::JsonPrimitive)).toString(),
        )

    /** Puts the bridge back on its own key after a pairing that did not finish. */
    fun revertToCurrentKey(gatewayId: String): String = startExecution("config/$gatewayId/io/revertToCurrentKey")

    private fun startExecution(
        path: String,
        jsonBody: String = "",
    ): String = http.send(http.post(path, jsonBody)) { it.parseOrNull<ExecutionResponse>()?.execId }

    @Serializable
    data class OverkizEvent(
        val name: String = "",
        val execId: String? = null,
        val newState: String? = null,
        val failureType: String? = null,
    )

    @Serializable
    private data class ListenerResponse(
        val id: String? = null,
    )

    @Serializable
    private data class ExecutionResponse(
        val execId: String? = null,
    )
}
