package com.gbetton.radiator.core.network

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.Response

/** JSON settings shared by every API call: the APIs add fields over time, which the app ignores. */
val ApiJson = Json { ignoreUnknownKeys = true }

/** HTTP status codes the app reacts to. */
object HttpStatus {
    const val OK = 200
    const val NO_CONTENT = 204
    const val UNAUTHORIZED = 401
    const val TOO_MANY_REQUESTS = 429
    const val SERVER_ERROR = 500
}

/** Decodes the response body as [T], or returns null when it is not the expected JSON. */
inline fun <reified T> Response.parseOrNull(): T? =
    try {
        ApiJson.decodeFromString<T>(body.string())
    } catch (_: SerializationException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

/** Resolves [path] against this base URL; the paths are constants, so a failure is a programming error. */
fun HttpUrl.resolveOrThrow(path: String): HttpUrl =
    requireNotNull(resolve(path)) { "Cannot resolve $path against $this" }
