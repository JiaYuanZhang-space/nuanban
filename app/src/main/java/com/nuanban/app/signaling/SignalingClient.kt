package com.nuanban.app.signaling

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

// 连接 P1 信令 WebSocket：连上自动发 auth，把服务器消息转成 Incoming 经 onIncoming 回调暴露。
// 关键：socket 未打开前调用 send() 的消息先入队，onOpen 时先发 auth 再 flush，避免静默丢包。
class SignalingClient(
    private val url: String,
    private val client: OkHttpClient = OkHttpClient(),
    private val onIncoming: (Incoming) -> Unit,
) {
    private val lock = Any()
    private var ws: WebSocket? = null
    private var open = false
    private var auth: Outgoing.Auth? = null
    private val pending = ArrayDeque<String>()   // 未连上前排队的待发消息

    fun connect(deviceId: String, token: String) {
        synchronized(lock) { auth = Outgoing.Auth(deviceId, token) }
        val req = Request.Builder().url(url).build()
        ws = client.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                synchronized(lock) {
                    open = true
                    auth?.let { webSocket.send(encodeOutgoing(it)) }   // auth 必须先发
                    while (pending.isNotEmpty()) webSocket.send(pending.removeFirst())
                }
            }
            override fun onMessage(webSocket: WebSocket, text: String) {
                parseIncoming(text)?.let(onIncoming)
            }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                synchronized(lock) { open = false }
            }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                synchronized(lock) { open = false }
            }
        })
    }

    fun send(msg: Outgoing) {
        val text = encodeOutgoing(msg)
        synchronized(lock) {
            val w = ws
            if (open && w != null) w.send(text) else pending.add(text)
        }
    }

    // cancel() 立即关闭 socket（不走优雅握手），避免读线程悬挂。
    // 不动注入的 OkHttpClient（可能被共享 / 需重连）——其生命周期由调用方管理。
    fun close() {
        synchronized(lock) {
            open = false
            pending.clear()
        }
        ws?.cancel()
        ws = null
    }
}
