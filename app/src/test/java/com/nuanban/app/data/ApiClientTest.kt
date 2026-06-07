package com.nuanban.app.data

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ApiClientTest {
    private lateinit var server: MockWebServer
    private lateinit var api: ApiClient

    @Before fun setup() {
        server = MockWebServer()
        server.start()
        api = ApiClient(server.url("/").toString().trimEnd('/'))
    }
    @After fun teardown() { server.shutdown() }

    @Test fun register_posts_and_parses() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"deviceId":"d1","token":"t1"}"""))
        val res = api.register("elder", "奶奶")
        assertEquals(RegisterResponse("d1", "t1"), res)

        val req: RecordedRequest = server.takeRequest()
        assertEquals("POST", req.method)
        assertEquals("/api/devices/register", req.path)
        assertTrue(req.body.readUtf8().contains("\"role\":\"elder\""))
    }

    @Test fun start_pairing_sends_bearer() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"code":"ABC234"}"""))
        val code = api.startPairing("t-elder")
        assertEquals("ABC234", code)
        val req = server.takeRequest()
        assertEquals("/api/pairing/start", req.path)
        assertEquals("Bearer t-elder", req.getHeader("Authorization"))
    }

    @Test fun create_binding_posts_code() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"elderId":"d-elder"}"""))
        val elderId = api.createBinding("t-helper", "ABC234")
        assertEquals("d-elder", elderId)
        val req = server.takeRequest()
        assertEquals("/api/bindings", req.path)
        assertEquals("Bearer t-helper", req.getHeader("Authorization"))
        assertTrue(req.body.readUtf8().contains("\"code\":\"ABC234\""))
    }

    @Test fun list_peers_parses_array() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"peers":[{"deviceId":"d1","name":"奶奶","role":"elder"}]}"""))
        val peers = api.listPeers("t-helper")
        assertEquals(listOf(Peer("d1", "奶奶", "elder")), peers)
    }

    @Test fun non_2xx_throws_ApiException() {
        server.enqueue(MockResponse().setResponseCode(400).setBody("""{"error":"bad"}"""))
        var threw = false
        try { runBlocking { api.register("robot", "x") } } catch (e: ApiException) { threw = true; assertEquals(400, e.code) }
        assertTrue(threw)
    }
}
