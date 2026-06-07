package com.nuanban.app.signaling

import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

class SignalingClientTest {
    private lateinit var server: MockWebServer

    @Before fun setup() { server = MockWebServer(); server.start() }
    @After fun teardown() { server.shutdown() }

    private fun enqueueWsServer(serverSocketHolder: Array<WebSocket?>, received: LinkedBlockingQueue<String>) {
        server.enqueue(MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: okhttp3.Response) { serverSocketHolder[0] = webSocket }
            override fun onMessage(webSocket: WebSocket, text: String) { received.add(text) }
        }))
    }

    @Test fun connects_sends_auth_and_surfaces_authok() {
        val serverWs = arrayOfNulls<WebSocket>(1)
        val serverGot = LinkedBlockingQueue<String>()
        enqueueWsServer(serverWs, serverGot)

        val incoming = LinkedBlockingQueue<Incoming>()
        val url = "ws://${server.hostName}:${server.port}/"
        val client = SignalingClient(url, OkHttpClient()) { incoming.add(it) }
        client.connect(deviceId = "d1", token = "t1")

        val authMsg = serverGot.poll(2, TimeUnit.SECONDS)
        assertEquals("""{"type":"auth","deviceId":"d1","token":"t1"}""", authMsg)

        serverWs[0]!!.send("""{"type":"auth-ok"}""")
        assertEquals(Incoming.AuthOk, incoming.poll(2, TimeUnit.SECONDS))

        client.close()
    }

    @Test fun forwards_call_and_surfaces_incoming_messages() {
        val serverWs = arrayOfNulls<WebSocket>(1)
        val serverGot = LinkedBlockingQueue<String>()
        enqueueWsServer(serverWs, serverGot)

        val incoming = LinkedBlockingQueue<Incoming>()
        val url = "ws://${server.hostName}:${server.port}/"
        val client = SignalingClient(url, OkHttpClient()) { incoming.add(it) }
        client.connect("helper", "th")
        assertEquals("""{"type":"auth","deviceId":"helper","token":"th"}""", serverGot.poll(2, TimeUnit.SECONDS))

        client.send(Outgoing.Call("elder"))
        assertEquals("""{"type":"call","to":"elder"}""", serverGot.poll(2, TimeUnit.SECONDS))

        serverWs[0]!!.send("""{"type":"peer-offline","to":"elder"}""")
        assertEquals(Incoming.PeerOffline("elder"), incoming.poll(2, TimeUnit.SECONDS))

        client.close()
    }

    @Test fun ignores_unparseable_server_message() {
        val serverWs = arrayOfNulls<WebSocket>(1)
        val serverGot = LinkedBlockingQueue<String>()
        enqueueWsServer(serverWs, serverGot)
        val incoming = LinkedBlockingQueue<Incoming>()
        val client = SignalingClient("ws://${server.hostName}:${server.port}/", OkHttpClient()) { incoming.add(it) }
        client.connect("d1", "t1")
        serverGot.poll(2, TimeUnit.SECONDS) // auth
        serverWs[0]!!.send("garbage-not-json")
        assertTrue(incoming.poll(500, TimeUnit.MILLISECONDS) == null)
        client.close()
    }
}
