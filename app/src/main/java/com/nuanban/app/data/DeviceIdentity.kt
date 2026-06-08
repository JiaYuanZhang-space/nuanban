package com.nuanban.app.data

import android.annotation.SuppressLint
import android.content.Context
import android.provider.Settings
import java.util.UUID

// 永久设备编号来源：Settings.Secure.ANDROID_ID（SSAID）。
// 重装 / 清数据后不变（同签名同设备同用户），工厂重置才变。
// 取不到（极少数设备返回 null 或历史 bug 值）则回退一次性 UUID——
// 仅在首次注册时调用，结果随 Credentials 持久化，故回退值也稳定。
object DeviceIdentity {
    private const val KNOWN_BAD_SSAID = "9774d56d682e549c"

    @SuppressLint("HardwareIds")
    fun fingerprint(context: Context): String {
        val ssaid = Settings.Secure.getString(
            context.contentResolver, Settings.Secure.ANDROID_ID
        )
        return if (!ssaid.isNullOrBlank() && ssaid != KNOWN_BAD_SSAID) {
            "and-$ssaid"
        } else {
            "uuid-${UUID.randomUUID()}"
        }
    }
}
