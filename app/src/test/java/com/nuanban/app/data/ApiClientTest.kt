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

    @Test fun register_posts_deviceId_and_name() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"deviceId":"fp-1","token":"t1"}"""))
        val res = api.register("fp-1", "奶奶")
        assertEquals(RegisterResponse("fp-1", "t1"), res)

        val req: RecordedRequest = server.takeRequest()
        assertEquals("POST", req.method)
        assertEquals("/api/devices/register", req.path)
        val body = req.body.readUtf8()
        assertTrue(body.contains("\"deviceId\":\"fp-1\""))
        assertTrue(body.contains("\"name\":\"奶奶\""))
    }

    @Test fun bind_by_code_posts_elderCode_with_bearer() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"elderId":"fp-elder"}"""))
        val elderId = api.bindByCode("t-helper", "fp-elder")
        assertEquals("fp-elder", elderId)
        val req = server.takeRequest()
        assertEquals("/api/bindings", req.path)
        assertEquals("Bearer t-helper", req.getHeader("Authorization"))
        assertTrue(req.body.readUtf8().contains("\"elderCode\":\"fp-elder\""))
    }

    @Test fun list_peers_parses_array() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"peers":[{"deviceId":"d1","name":"奶奶","role":"elder"}]}"""))
        val peers = api.listPeers("t-helper")
        assertEquals(listOf(Peer("d1", "奶奶", "elder")), peers)
    }

    @Test fun non_2xx_throws_ApiException() {
        server.enqueue(MockResponse().setResponseCode(400).setBody("""{"error":"bad"}"""))
        var threw = false
        try { runBlocking { api.register("", "x") } } catch (e: ApiException) { threw = true; assertEquals(400, e.code) }
        assertTrue(threw)
    }
}
