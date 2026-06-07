package com.nuanban.app.ui

import com.nuanban.app.data.*

class FakeApi(
    private val registerResult: Credentials? = null,
    private val pairingCode: String = "CODE00",
    private val bindElderId: String = "elder-x",
    private val peersResult: List<Peer> = emptyList(),
) : ElderApi, HelperApi {
    var lastBindCode: String? = null
    override suspend fun register(role: String, name: String): RegisterResponse {
        val c = registerResult ?: Credentials("dev-$role", "tok-$role", role, name)
        return RegisterResponse(c.deviceId, c.token)
    }
    override suspend fun startPairing(elderToken: String): String = pairingCode
    override suspend fun createBinding(helperToken: String, code: String): String {
        lastBindCode = code; return bindElderId
    }
    override suspend fun listPeers(token: String): List<Peer> = peersResult
}
