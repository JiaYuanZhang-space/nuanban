package com.nuanban.app.pairing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ElderCodeTest {
    @Test fun encode_prefixes() {
        assertEquals("nuanban:and-abc123", ElderCode.encode("and-abc123"))
    }

    @Test fun decode_strips_prefix() {
        assertEquals("and-abc123", ElderCode.decode("nuanban:and-abc123"))
    }

    @Test fun decode_accepts_plain_typed_code() {
        assertEquals("and-abc123", ElderCode.decode("and-abc123"))
    }

    @Test fun decode_trims_whitespace() {
        assertEquals("and-abc123", ElderCode.decode("  nuanban:and-abc123  "))
    }

    @Test fun decode_rejects_blank() {
        assertNull(ElderCode.decode(""))
        assertNull(ElderCode.decode("   "))
        assertNull(ElderCode.decode("nuanban:"))
    }
}
