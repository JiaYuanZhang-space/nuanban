package com.nuanban.app.rtc

import org.junit.Assert.assertEquals
import org.junit.Test

class CoordinatesTest {
    @Test fun denormalize_maps_to_pixels() {
        assertEquals(540f, denormX(0.5, 1080), 0.001f)
        assertEquals(1200f, denormY(0.5, 2400), 0.001f)
        assertEquals(0f, denormX(0.0, 1080), 0.001f)
        assertEquals(1080f, denormX(1.0, 1080), 0.001f)
    }
    @Test fun normalize_maps_to_unit() {
        assertEquals(0.5, normX(540f, 1080), 0.0001)
        assertEquals(0.25, normY(600f, 2400), 0.0001)
    }
    @Test fun clamps_out_of_range() {
        assertEquals(1080f, denormX(1.5, 1080), 0.001f)
        assertEquals(0f, denormX(-0.2, 1080), 0.001f)
    }
}
