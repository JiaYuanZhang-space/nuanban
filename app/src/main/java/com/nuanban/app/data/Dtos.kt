package com.nuanban.app.data

import kotlinx.serialization.Serializable

@Serializable data class RegisterRequest(val role: String, val name: String)
@Serializable data class RegisterResponse(val deviceId: String, val token: String)
@Serializable data class PairingStartResponse(val code: String)
@Serializable data class BindRequest(val code: String)
@Serializable data class BindResponse(val elderId: String)
@Serializable data class Peer(val deviceId: String, val name: String, val role: String)
@Serializable data class PeersResponse(val peers: List<Peer>)
