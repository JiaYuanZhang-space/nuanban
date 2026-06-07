package com.nuanban.app.data

data class Credentials(
    val deviceId: String,
    val token: String,
    val role: String,   // "elder" | "helper"
    val name: String,
)

interface CredentialStore {
    suspend fun load(): Credentials?
    suspend fun save(c: Credentials)
    suspend fun clear()
}
