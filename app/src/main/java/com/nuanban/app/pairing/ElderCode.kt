package com.nuanban.app.pairing

// 二维码内容 = 老人永久编号，带前缀辨识：nuanban:<deviceId>
// decode 同时接受带前缀的扫码结果和帮手手动输入的纯编号。
object ElderCode {
    private const val PREFIX = "nuanban:"

    fun encode(code: String): String = "$PREFIX$code"

    fun decode(raw: String): String? {
        val c = raw.trim().removePrefix(PREFIX).trim()
        return c.ifBlank { null }
    }
}
