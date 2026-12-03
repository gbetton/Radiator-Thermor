package com.gbetton.radiator.feature.login.data

import org.junit.Assert.assertFalse
import org.junit.Test

class CredentialsTest {
    @Test
    fun `toString never reveals the password`() {
        val text = Credentials(username = "jane@example.com", password = "s3cret").toString()

        assertFalse(text.contains("s3cret"))
    }
}
