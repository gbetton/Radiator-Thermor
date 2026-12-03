package com.gbetton.radiator.feature.addbridge.data

import com.gbetton.radiator.core.network.ApiJson
import com.gbetton.radiator.core.network.isTransientError
import com.gbetton.radiator.core.network.parseOrNull
import com.gbetton.radiator.feature.login.data.AtlanticUserClient
import com.gbetton.radiator.feature.login.data.AtlanticUserFailure
import com.gbetton.radiator.feature.login.data.catchAtlanticUserFailures
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Adds a Cozytouch bridge to the account through the Atlantic API, as the Cozytouch app does. This API is not
 * documented: the requests below were read from the Cozytouch app (version 3.35.0), and have not been tried
 * on a real bridge. Like that app, it registers the bridge by the PIN of its label, finds the account's home
 * or creates one, then attaches the bridge to the home and follows that execution until it ends.
 *
 * Unlike the Cozytouch app, the home it creates holds no details: [homeName], France and euros only.
 */
class AtlanticBridgePairing(
    private val userClient: AtlanticUserClient,
    /** Name of the home created for an account without one, shown in the Cozytouch app. */
    private val homeName: String,
    private val polling: Polling = Polling(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : BridgePairing {
    /** A bridge counts once it is attached to a home: a bridge only registered cannot reach any radiator. */
    override suspend fun hasBridge(): BridgeResult<Boolean> = call { gateways().any { it.setupId != null } }

    override suspend fun addBridge(pin: String): BridgeResult<Unit> =
        call {
            val serialNumber = BridgePin.format(pin)
            val registered = gateways().firstOrNull { it.serialNumber == serialNumber }
            // A previous attempt that timed out may have attached the bridge after all: it is added already.
            if (registered?.setupId != null) return@call
            // A previous attempt may have registered the bridge before failing: it is reused, not registered again.
            val gatewayId =
                registered?.id
                    ?: post<Int>(
                        "gateways",
                        OPERATION_CREATE_GATEWAY,
                        ApiJson.encodeToString(NewGatewayBody(serialNumber)),
                    )
            val setupId =
                get<List<SetupViewBody>>("cozytouch/setupviewv2", OPERATION_SETUPS).firstOrNull()?.id
                    ?: post<SetupIdBody>(
                        "v2/setups",
                        OPERATION_CREATE_SETUP,
                        ApiJson.encodeToString(minimalHome(homeName)),
                    ).setupId
            val attach = ApiJson.encodeToString(AttachBody(gatewayId))
            val executionId = post<Int>("executions/setups/$setupId/attach-gateway", OPERATION_ATTACH, attach)
            awaitExecution(executionId)
        }

    /** Polls the execution until it is done, fails, or the [polling] timeout has passed. */
    private suspend fun awaitExecution(executionId: Int) {
        repeat((polling.timeout / polling.interval).toInt()) {
            polling.sleep(polling.interval)
            val state = get<ExecutionBody>("executions/$executionId", OPERATION_EXECUTION).state
            when (state?.let(::executionState)) {
                STATE_DONE -> return
                STATE_ERROR -> throw PairingException(BridgeError.FAILED)
                else -> Unit
            }
        }
        throw PairingException(BridgeError.TIMEOUT)
    }

    /** The state as a number: the API may send its code, or its name. */
    private fun executionState(state: JsonElement): Int? {
        val primitive = state as? JsonPrimitive ?: return null
        return primitive.intOrNull ?: STATE_NAMES.indexOf(primitive.content.uppercase()).takeIf { it >= 0 }
    }

    private fun gateways(): List<GatewayBody> = get("gateways/", OPERATION_GATEWAYS)

    private suspend fun <T> call(block: suspend () -> T): BridgeResult<T> =
        withContext(ioDispatcher) {
            catchAtlanticUserFailures(onFailure = { BridgeResult.Failure(it.toBridgeError()) }) {
                try {
                    BridgeResult.Success(block())
                } catch (e: PairingException) {
                    BridgeResult.Failure(e.error)
                }
            }
        }

    private fun AtlanticUserFailure.toBridgeError(): BridgeError =
        when (this) {
            AtlanticUserFailure.NETWORK -> BridgeError.NETWORK
            AtlanticUserFailure.SERVICE_UNAVAILABLE -> BridgeError.SERVICE_UNAVAILABLE
            AtlanticUserFailure.SESSION_EXPIRED -> BridgeError.SESSION_EXPIRED
        }

    private inline fun <reified T> get(
        path: String,
        operationId: String,
    ): T = userClient.send(path, operationId) { get() }.use { it.read<T>() }

    /** Posts the JSON [body] and reads the answer as [T]. */
    private inline fun <reified T> post(
        path: String,
        operationId: String,
        body: String,
    ): T = userClient.send(path, operationId) { post(body.toRequestBody(JSON_MEDIA_TYPE)) }.use { it.read<T>() }

    private inline fun <reified T> Response.read(): T {
        if (!isSuccessful) {
            throw PairingException(if (isTransientError) BridgeError.SERVICE_UNAVAILABLE else BridgeError.REJECTED)
        }
        return parseOrNull<T>() ?: throw PairingException(BridgeError.SERVICE_UNAVAILABLE)
    }

    /** How the attachment is followed: every [interval], for up to [timeout], waiting with [sleep]. */
    class Polling(
        val interval: Duration = 2.seconds,
        val timeout: Duration = 180.seconds,
        val sleep: suspend (Duration) -> Unit = { delay(it) },
    )

    private class PairingException(
        val error: BridgeError,
    ) : Exception(error.name)

    @Serializable
    private data class GatewayBody(
        val id: Int,
        val serialNumber: String? = null,
        /** The home the bridge is attached to, or null while it is only registered. */
        val setupId: Int? = null,
    )

    @Serializable
    private data class NewGatewayBody(
        val serialNumber: String,
    )

    @Serializable
    private data class SetupViewBody(
        val id: Int,
    )

    @Serializable
    private data class SetupIdBody(
        val setupId: Int,
    )

    @Serializable
    private data class AttachBody(
        val gatewayId: Int,
    )

    @Serializable
    private data class ExecutionBody(
        val state: JsonElement? = null,
    )

    /** The fields of a home that the Cozytouch app always sends; the codes 0 mean « not specified ». */
    @Serializable
    private data class HomeBody(
        val name: String,
        val address: AddressBody,
        val currency: String,
        val type: Int,
        val setupBuildingDate: Int,
        val mainHeatingEnergy: Int,
        val mainDHWEnergy: Int,
    )

    @Serializable
    private data class AddressBody(
        val country: String,
    )

    private companion object {
        const val OPERATION_GATEWAYS = "GacomaWcfService.GatewayService.GetGateways"
        const val OPERATION_CREATE_GATEWAY = "GacomaWcfService.GatewayService.CreateGateway"
        const val OPERATION_SETUPS = "GacomaWcfService.ViewService.GetSetupView"
        const val OPERATION_CREATE_SETUP = "GacomaWcfService.SetupsService.CreateUserSetup"
        const val OPERATION_ATTACH = "GacomaWcfService.SetupService.StartAttachGatewayExecution"
        const val OPERATION_EXECUTION = "GacomaWcfService.ExecutionService.GetState"

        /** Execution states of the Cozytouch app, by code: UNKNOWN, WAITING_EXECUTION, IN_PROGRESS, DONE, ERROR. */
        val STATE_NAMES = listOf("UNKNOWN", "WAITING_EXECUTION", "IN_PROGRESS", "DONE", "ERROR")
        const val STATE_DONE = 3
        const val STATE_ERROR = 4

        /** Heating energy code of the Cozytouch app for individual electric heating, as Thermor radiators are. */
        const val ELECTRIC_HEATING = 1

        fun minimalHome(name: String) =
            HomeBody(
                name = name,
                address = AddressBody(country = "FR"),
                currency = "EUR",
                type = 0,
                setupBuildingDate = 0,
                mainHeatingEnergy = ELECTRIC_HEATING,
                mainDHWEnergy = 0,
            )

        val JSON_MEDIA_TYPE = "application/json".toMediaType()
    }
}
