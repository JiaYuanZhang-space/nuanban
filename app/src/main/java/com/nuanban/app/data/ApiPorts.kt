package com.nuanban.app.data

// 帮手端 ViewModel 依赖的窄接口，便于测试替身
interface HelperApi {
    suspend fun bindByCode(token: String, elderCode: String): String
    suspend fun listPeers(token: String): List<Peer>
    suspend fun deletePeer(token: String, peerId: String)
}
