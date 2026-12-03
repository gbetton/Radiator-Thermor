package com.gbetton.radiator.core.network

import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.HttpUrl
import org.junit.rules.ExternalResource

/** A fake Atlantic API for the tests of the repositories that call it, started and stopped around each test. */
class AtlanticServerRule : ExternalResource() {
    val server = MockWebServer()

    /** Base URL of the fake Atlantic API, to pass as `atlanticApiUrl`. */
    val url: HttpUrl
        get() = server.url("/atlantic/")

    override fun before() {
        server.start()
    }

    override fun after() {
        server.close()
    }

    fun json(
        code: Int,
        body: String,
    ): MockResponse =
        MockResponse
            .Builder()
            .code(code)
            .addHeader("Content-Type", "application/json")
            .body(body)
            .build()

    /** Answers the next request, the app token request, with a token. */
    fun enqueueAppToken() = server.enqueue(json(200, """{"access_token":"app-token","token_type":"Bearer"}"""))
}
