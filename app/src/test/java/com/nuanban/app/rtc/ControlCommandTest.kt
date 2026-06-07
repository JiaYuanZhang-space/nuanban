package com.nuanban.app.rtc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ControlCommandTest {
    @Test fun tap_round_trips() {
        val c = ControlCommand.Tap(0.5, 0.3)
        assertEquals(c, parseControl(encodeControl(c)))
        assertEquals("""{"t":"tap","x":0.5,"y":0.3}""", encodeControl(c))
    }
    @Test fun swipe_round_trips() {
        val c = ControlCommand.Swipe(0.1, 0.2, 0.3, 0.4, 250)
        assertEquals(c, parseControl(encodeControl(c)))
    }
    @Test fun text_round_trips() {
        val c = ControlCommand.Text("你好")
        assertEquals(c, parseControl(encodeControl(c)))
    }
    @Test fun key_round_trips() {
        assertEquals(ControlCommand.Key("back"), parseControl(encodeControl(ControlCommand.Key("back"))))
        assertEquals(ControlCommand.Key("home"), parseControl(encodeControl(ControlCommand.Key("home"))))
    }
    @Test fun parse_rejects_garbage() {
        assertNull(parseControl("not json"))
        assertNull(parseControl("""{"t":"weird"}"""))
    }
}
