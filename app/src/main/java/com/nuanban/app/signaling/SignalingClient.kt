package com.nuanban.app.signaling

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

// 连接 P1 信令 WebSocket：自动发 auth，消息转 Incoming 经回调暴露。
// 关键稳定性：
//  - 未连上前 send() 的消息入队，onOpen 先发 auth 再 flush（不丢呼叫）。
//  - 断线（onFailure/onClosed）自动退避重连并重新 auth（老人端自愈保持在线）。
class SignalingClient(
    private val url: String,
    private val client: OkHttpClient = OkHttpClient(),
    private val onIncoming: (Incoming) -> Unit,
) {
    private val lock = Any()
    private var ws: WebSocket? = null
    private var open = false
    private var auth: Outgoing.Auth? = null
    private val pending = ArrayDeque<String>()
    private var closedByUser = false
    private var attempts = 0
    private val scheduler = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "sig-reconnect").apply { isDaemon = true }
    }

    fun connect(deviceId: String, token: String) {
        synchronized(lock) {
            auth = Outgoing.Auth(deviceId, token)
            closedByUser = false
        }
        openSocket()
    }

    private fun openSocket() {
        synchronized(lock) { if (closedByUser) return }
        val req = Request.Builder().url(url).build()
        val socket = client.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                synchronized(lock) {
                    open = true
                    attempts = 0
                    auth?.let { webSocket.send(encodeOutgoing(it)) }
                    while (pending.isNotEmpty()) webSocket.send(pending.removeFirst())
                }
            }
            override fun onMessage(webSocket: WebSocket, text: String) {
                parseIncoming(text)?.let(onIncoming)
            }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                onDrop()
            }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                onDrop()
            }
        })
        synchronized(lock) { ws = socket }
    }

    private fun onDrop() {
        synchronized(lock) {
            open = false
            if (closedByUser) return
            val delaySec = (1L shl attempts.coerceAtMost(4)).coerceAtMost(30L) // 1,2,4,8,16,…≤30
            attempts++
            scheduler.schedule({ openSocket() }, delaySec, TimeUnit.SECONDS)
        }
    }

    fun send(msg: Outgoing) {
        val text = encodeOutgoing(msg)
        synchronized(lock) {
            val w = ws
            if (open && w != null) w.send(text) else pending.add(text)
        }
    }

    fun close() {
        synchronized(lock) {
            closedByUser = true
            open = false
            pending.clear()
        }
        ws?.cancel()
        ws = null
        scheduler.shutdownNow()
    }
}
