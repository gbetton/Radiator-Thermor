package com.gbetton.radiator.core.network

import mockwebserver3.RecordedRequest
import org.junit.Assert.assertEquals

/** Checks a request to the Atlantic API made as the user: its [method], [path], [operationId] and [token]. */
fun RecordedRequest.assertAtlanticCall(
    method: String,
    path: String,
    operationId: String,
    token: String = "user-token",
) {
    assertEquals(method, this.method)
    assertEquals(path, url.encodedPath)
    assertEquals("Bearer $token", headers["Authorization"])
    assertEquals(operationId, headers["X-Operation-ID"])
}
