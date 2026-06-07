package com.nuanban.app.pairing

// 二维码内容：nuanban:v1:<elderId>:<code>
data class PairingPayload(val elderId: String, val code: String) {
    companion object {
        private const val PREFIX = "nuanban:v1:"

        fun encode(elderId: String, code: String): String = "$PREFIX$elderId:$code"

        fun decode(raw: String): PairingPayload? {
            if (!raw.startsWith(PREFIX)) return null
            val rest = raw.removePrefix(PREFIX)
            val parts = rest.split(":")
            if (parts.size != 2 || parts[0].isEmpty() || parts[1].isEmpty()) return null
            return PairingPayload(parts[0], parts[1])
        }
    }
}
