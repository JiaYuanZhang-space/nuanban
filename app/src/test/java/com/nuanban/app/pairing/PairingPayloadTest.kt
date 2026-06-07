package com.nuanban.app.pairing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PairingPayloadTest {
    @Test fun round_trips() {
        val s = PairingPayload.encode(elderId = "elder-123", code = "ABC234")
        val p = PairingPayload.decode(s)
        assertEquals(PairingPayload("elder-123", "ABC234"), p)
    }

    @Test fun encode_format_is_prefixed() {
        assertEquals("nuanban:v1:elder-123:ABC234", PairingPayload.encode("elder-123", "ABC234"))
    }

    @Test fun decode_rejects_wrong_prefix() {
        assertNull(PairingPayload.decode("https://evil.example/x"))
        assertNull(PairingPayload.decode("nuanban:v2:a:b"))
    }

    @Test fun decode_rejects_malformed() {
        assertNull(PairingPayload.decode("nuanban:v1:onlyone"))
        assertNull(PairingPayload.decode(""))
    }
}
