package com.nuanban.app.signaling

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

// 连接 P1 信令 WebSocket：连上自动发 auth，把服务器消息转成 Incoming 经 onIncoming 回调暴露。
class SignalingClient(
    private val url: String,
    private val client: OkHttpClient = OkHttpClient(),
    private val onIncoming: (Incoming) -> Unit,
) {
    private var ws: WebSocket? = null
    private var pendingAuth: Outgoing.Auth? = null

    fun connect(deviceId: String, token: String) {
        pendingAuth = Outgoing.Auth(deviceId, token)
        val req = Request.Builder().url(url).build()
        ws = client.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                pendingAuth?.let { webSocket.send(encodeOutgoing(it)) }
            }
            override fun onMessage(webSocket: WebSocket, text: String) {
                parseIncoming(text)?.let(onIncoming)
            }
        })
    }

    fun send(msg: Outgoing) {
        ws?.send(encodeOutgoing(msg))
    }

    // cancel() 立即关闭 socket（不走优雅握手），避免读线程悬挂。
    // 不动注入的 OkHttpClient（可能被共享 / 需重连）——其生命周期由调用方管理。
    fun close() {
        ws?.cancel()
        ws = null
    }
}
