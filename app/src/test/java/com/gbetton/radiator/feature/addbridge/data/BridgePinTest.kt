package com.gbetton.radiator.feature.addbridge.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BridgePinTest {
    @Test
    fun `only the first 12 digits are kept`() {
        assertEquals("123456789012", BridgePin.digits("1234-5678 9012 34a"))
    }

    @Test
    fun `the digits are grouped by 4, as on the label`() {
        assertEquals("1234-5678-9012", BridgePin.format("123456789012"))
        assertEquals("1234-56", BridgePin.format("123456"))
        assertEquals("", BridgePin.format(""))
    }

    @Test
    fun `the PIN is found in the text of a QR code`() {
        assertEquals("123456789012", BridgePin.fromQrCode("1234-5678-9012"))
        assertEquals("123456789012", BridgePin.fromQrCode("PIN:123456789012;SN=ABC"))
        assertEquals("123456789012", BridgePin.fromQrCode("1234 5678 9012"))
        assertNull(BridgePin.fromQrCode("https://example.com/bridge"))
    }
}
