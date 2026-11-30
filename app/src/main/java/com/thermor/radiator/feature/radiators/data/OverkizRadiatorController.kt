package com.thermor.radiator.feature.radiators.data

import com.thermor.radiator.core.network.OVERKIZ_API_URL
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Sends radiator commands through Overkiz, with the session opened at login, and waits for their outcome.
 *
 * Overkiz accepts a command (`exec/apply`) before the radiator carries it out, so accepting is not
 * success. Before sending, the controller registers an event listener; it then fetches the events until
 * the execution is reported COMPLETED or FAILED, or [confirmationTimeout] passes.
 */
class OverkizRadiatorController(
    private val client: OkHttpClient,
    private val overkizApiUrl: HttpUrl = OVERKIZ_API_URL.toHttpUrl(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val pollInterval: Duration = 1.seconds,
    private val confirmationTimeout: Duration = 60.seconds,
) : RadiatorController {
    override suspend fun setPower(
        radiatorId: String,
        on: Boolean,
    ): CommandResult =
        execute(
            radiatorId,
            OverkizCommands.SET_OPERATING_MODE,
            JsonPrimitive(if (on) OverkizCommands.MODE_ON else OverkizCommands.MODE_OFF),
        )

    override suspend fun setSetpoint(
        radiatorId: String,
        celsius: Double,
    ): CommandResult = execute(radiatorId, OverkizCommands.SET_TARGET_TEMPERATURE, JsonPrimitive(celsius))

    private suspend fun execute(
        deviceUrl: String,
        command: String,
        parameter: JsonPrimitive,
    ): CommandResult =
        withContext(ioDispatcher) {
            val listenerId =
                try {
                    registerListener()
                } catch (e: CommandException) {
                    return@withContext CommandResult.Failure(e.error)
                } catch (_: IOException) {
                    return@withContext CommandResult.Failure(CommandError.NETWORK)
                }
            try {
                val execId =
                    try {
                        apply(deviceUrl, command, parameter)
                    } catch (e: CommandException) {
                        return@withContext CommandResult.Failure(e.error)
                    } catch (_: IOException) {
                        return@withContext CommandResult.Failure(CommandError.NETWORK)
                    }
                waitForOutcome(listenerId, execId)
            } finally {
                unregisterListener(listenerId)
            }
        }

    private fun registerListener(): String =
        post("events/register", EMPTY_BODY).use { response ->
            failOnError(response)
            response.parse<ListenerResponse>()?.id ?: throw CommandException(CommandError.SERVICE_UNAVAILABLE)
        }

    private fun apply(
        deviceUrl: String,
        command: String,
        parameter: JsonPrimitive,
    ): String {
        val body =
            buildJsonObject {
                put("label", EXECUTION_LABEL)
                putJsonArray("actions") {
                    addJsonObject {
                        put("deviceURL", deviceUrl)
                        putJsonArray("commands") {
                            addJsonObject {
                                put("name", command)
                                putJsonArray("parameters") { add(parameter) }
                            }
                        }
                    }
                }
            }
        return post("exec/apply", body.toString()).use { response ->
            failOnError(response, rejectedOnClientError = true)
            response.parse<ExecutionResponse>()?.execId ?: throw CommandException(CommandError.SERVICE_UNAVAILABLE)
        }
    }

    /** Once the command is sent, any problem leaves its outcome unknown, so it is reported as unconfirmed. */
    private suspend fun waitForOutcome(
        listenerId: String,
        execId: String,
    ): CommandResult =
        withTimeoutOrNull(confirmationTimeout) {
            var outcome: CommandResult? = null
            while (outcome == null) {
                val state =
                    try {
                        fetchExecutionState(listenerId, execId)
                    } catch (_: IOException) {
                        null
                    } catch (_: CommandException) {
                        null
                    }
                outcome =
                    when (state) {
                        STATE_COMPLETED -> CommandResult.Success
                        STATE_FAILED -> CommandResult.Failure(CommandError.REJECTED)
                        else -> null
                    }
                if (outcome == null) delay(pollInterval)
            }
            outcome
        } ?: CommandResult.Failure(CommandError.NO_CONFIRMATION)

    /** Returns the final state of [execId] if the fetched events contain it, otherwise null. */
    private fun fetchExecutionState(
        listenerId: String,
        execId: String,
    ): String? =
        post("events/$listenerId/fetch", EMPTY_BODY).use { response ->
            failOnError(response)
            response
                .parse<List<OverkizEvent>>()
                .orEmpty()
                .lastOrNull { it.name == EXECUTION_STATE_CHANGED && it.execId == execId && it.newState in FINAL_STATES }
                ?.newState
        }

    private fun unregisterListener(listenerId: String) {
        try {
            post("events/$listenerId/unregister", EMPTY_BODY).close()
        } catch (_: IOException) {
            // The listener expires on its own after a few minutes without fetches.
        }
    }

    private fun post(
        path: String,
        jsonBody: String,
    ): Response {
        val url = requireNotNull(overkizApiUrl.resolve(path)) { "Cannot resolve $path" }
        val request =
            Request
                .Builder()
                .url(url)
                .post(jsonBody.toRequestBody(JSON_MEDIA_TYPE))
                .build()
        return client.newCall(request).execute()
    }

    /** Throws when the response is an error. A client error on `exec/apply` means the command was refused. */
    private fun failOnError(
        response: Response,
        rejectedOnClientError: Boolean = false,
    ) {
        val error =
            when {
                response.isSuccessful -> null
                response.code == HTTP_UNAUTHORIZED -> CommandError.SESSION_EXPIRED
                rejectedOnClientError && response.code < HTTP_SERVER_ERROR -> CommandError.REJECTED
                else -> CommandError.SERVICE_UNAVAILABLE
            }
        if (error != null) throw CommandException(error)
    }

    private class CommandException(
        val error: CommandError,
    ) : Exception(error.name)

    @Serializable
    private data class ListenerResponse(
        val id: String? = null,
    )

    @Serializable
    private data class ExecutionResponse(
        val execId: String? = null,
    )

    @Serializable
    private data class OverkizEvent(
        val name: String = "",
        val execId: String? = null,
        val newState: String? = null,
    )

    private companion object {
        /** Shown in the Overkiz execution history. */
        const val EXECUTION_LABEL = "Radiateur app"

        const val EXECUTION_STATE_CHANGED = "ExecutionStateChangedEvent"
        const val STATE_COMPLETED = "COMPLETED"
        const val STATE_FAILED = "FAILED"
        val FINAL_STATES = setOf(STATE_COMPLETED, STATE_FAILED)

        const val EMPTY_BODY = ""
        const val HTTP_UNAUTHORIZED = 401
        const val HTTP_SERVER_ERROR = 500
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}

private val json = Json { ignoreUnknownKeys = true }

private inline fun <reified T> Response.parse(): T? =
    try {
        json.decodeFromString<T>(body.string())
    } catch (_: SerializationException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }
