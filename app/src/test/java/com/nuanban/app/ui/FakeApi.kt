package com.nuanban.app.ui

import com.nuanban.app.data.*

class FakeApi(
    private val bindElderId: String = "and-elder",
    private val peersResult: List<Peer> = emptyList(),
) : HelperApi {
    var lastBindCode: String? = null
    var lastDeletedPeer: String? = null

    override suspend fun bindByCode(token: String, elderCode: String): String {
        lastBindCode = elderCode; return bindElderId
    }
    override suspend fun listPeers(token: String): List<Peer> = peersResult
    override suspend fun deletePeer(token: String, peerId: String) { lastDeletedPeer = peerId }
}

class FakeAliasStore(private val map: MutableMap<String, String> = mutableMapOf()) : AliasStore {
    override suspend fun all(): Map<String, String> = map.toMap()
    override suspend fun set(peerId: String, alias: String) { map[peerId] = alias }
    override suspend fun remove(peerId: String) { map.remove(peerId) }
}
