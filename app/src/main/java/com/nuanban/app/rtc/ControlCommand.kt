package com.nuanban.app.rtc

import org.json.JSONObject

sealed interface ControlCommand {
    data class Tap(val x: Double, val y: Double) : ControlCommand
    data class Swipe(val x1: Double, val y1: Double, val x2: Double, val y2: Double, val ms: Int) : ControlCommand
    data class Text(val v: String) : ControlCommand
    data class Key(val v: String) : ControlCommand   // "back" | "home"
}

fun encodeControl(c: ControlCommand): String = when (c) {
    is ControlCommand.Tap -> """{"t":"tap","x":${c.x},"y":${c.y}}"""
    is ControlCommand.Swipe -> """{"t":"swipe","x1":${c.x1},"y1":${c.y1},"x2":${c.x2},"y2":${c.y2},"ms":${c.ms}}"""
    is ControlCommand.Text -> JSONObject().put("t", "text").put("v", c.v).toString()
    is ControlCommand.Key -> JSONObject().put("t", "key").put("v", c.v).toString()
}

fun parseControl(raw: String): ControlCommand? {
    val o = try { JSONObject(raw) } catch (e: Exception) { return null }
    return when (o.optString("t")) {
        "tap" -> ControlCommand.Tap(o.optDouble("x"), o.optDouble("y"))
        "swipe" -> ControlCommand.Swipe(
            o.optDouble("x1"), o.optDouble("y1"), o.optDouble("x2"), o.optDouble("y2"), o.optInt("ms")
        )
        "text" -> ControlCommand.Text(o.optString("v"))
        "key" -> ControlCommand.Key(o.optString("v"))
        else -> null
    }
}
