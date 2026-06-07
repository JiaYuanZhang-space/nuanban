package com.nuanban.app.signaling

import org.json.JSONObject

// 客户端→服务器
sealed interface Outgoing {
    data class Auth(val deviceId: String, val token: String) : Outgoing
    data class Call(val to: String) : Outgoing
    data class Accept(val to: String) : Outgoing
    data class Reject(val to: String) : Outgoing
    data class Hangup(val to: String) : Outgoing
    data class Offer(val to: String, val sdp: String) : Outgoing
    data class Answer(val to: String, val sdp: String) : Outgoing
    data class Ice(val to: String, val candidateJson: String) : Outgoing
}

// 服务器→客户端
sealed interface Incoming {
    object AuthOk : Incoming
    data class AuthFail(val reason: String) : Incoming
    data class IncomingCall(val from: String) : Incoming
    data class Accepted(val from: String) : Incoming
    data class Rejected(val from: String) : Incoming
    data class Hangup(val from: String) : Incoming
    data class Offer(val from: String, val sdp: String) : Incoming
    data class Answer(val from: String, val sdp: String) : Incoming
    data class Ice(val from: String, val candidateJson: String) : Incoming
    data class PeerOffline(val to: String) : Incoming
    data class Err(val reason: String) : Incoming
}

fun encodeOutgoing(msg: Outgoing): String = when (msg) {
    is Outgoing.Auth -> """{"type":"auth","deviceId":${q(msg.deviceId)},"token":${q(msg.token)}}"""
    is Outgoing.Call -> """{"type":"call","to":${q(msg.to)}}"""
    is Outgoing.Accept -> """{"type":"accept","to":${q(msg.to)}}"""
    is Outgoing.Reject -> """{"type":"reject","to":${q(msg.to)}}"""
    is Outgoing.Hangup -> """{"type":"hangup","to":${q(msg.to)}}"""
    is Outgoing.Offer -> """{"type":"offer","to":${q(msg.to)},"sdp":${q(msg.sdp)}}"""
    is Outgoing.Answer -> """{"type":"answer","to":${q(msg.to)},"sdp":${q(msg.sdp)}}"""
    is Outgoing.Ice -> """{"type":"ice","to":${q(msg.to)},"candidate":${msg.candidateJson}}"""
}

fun parseIncoming(raw: String): Incoming? {
    val obj = try { JSONObject(raw) } catch (e: Exception) { return null }
    return when (obj.optString("type")) {
        "auth-ok" -> Incoming.AuthOk
        "auth-fail" -> Incoming.AuthFail(obj.optString("reason"))
        "incoming-call" -> Incoming.IncomingCall(obj.optString("from"))
        "accepted" -> Incoming.Accepted(obj.optString("from"))
        "rejected" -> Incoming.Rejected(obj.optString("from"))
        "hangup" -> Incoming.Hangup(obj.optString("from"))
        "offer" -> Incoming.Offer(obj.optString("from"), obj.optString("sdp"))
        "answer" -> Incoming.Answer(obj.optString("from"), obj.optString("sdp"))
        "ice" -> Incoming.Ice(obj.optString("from"), obj.optJSONObject("candidate")?.toString() ?: "{}")
        "peer-offline" -> Incoming.PeerOffline(obj.optString("to"))
        "error" -> Incoming.Err(obj.optString("reason"))
        else -> null
    }
}

private fun q(s: String): String {
    val sb = StringBuilder("\"")
    for (c in s) when (c) {
        '"' -> sb.append("\\\"")
        '\\' -> sb.append("\\\\")
        '\n' -> sb.append("\\n")
        '\r' -> sb.append("\\r")
        '\t' -> sb.append("\\t")
        else -> sb.append(c)
    }
    return sb.append("\"").toString()
}
