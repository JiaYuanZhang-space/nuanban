package com.nuanban.app.data

data class Credentials(
    val deviceId: String,   // = 设备指纹，永久
    val token: String,
    val name: String,
)

interface CredentialStore {
    suspend fun load(): Credentials?
    suspend fun save(c: Credentials)
    suspend fun clear()
    // 本地"当前模式"：elder | helper | null（首次未选）。不属于身份。
    suspend fun loadMode(): String?
    suspend fun saveMode(mode: String?)
}
