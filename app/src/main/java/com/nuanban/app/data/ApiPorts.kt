package com.nuanban.app.data

// ViewModel 依赖的窄接口，便于测试替身
interface ElderApi {
    suspend fun register(role: String, name: String): RegisterResponse
    suspend fun startPairing(elderToken: String): String
}
interface HelperApi {
    suspend fun register(role: String, name: String): RegisterResponse
    suspend fun createBinding(helperToken: String, code: String): String
    suspend fun listPeers(token: String): List<Peer>
    suspend fun deletePeer(token: String, peerId: String)
}
