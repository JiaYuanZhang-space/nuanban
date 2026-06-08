package com.nuanban.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

class ApiException(val code: Int, message: String) : Exception(message)

class ApiClient(
    private val baseUrl: String,
    private val client: OkHttpClient = OkHttpClient(),
    private val json: Json = Json { ignoreUnknownKeys = true },
) : HelperApi {
    private val JSON = "application/json; charset=utf-8".toMediaType()

    // 设备指纹注册（幂等）。bootstrap 调用。
    suspend fun register(deviceId: String, name: String): RegisterResponse {
        val body = json.encodeToString(RegisterRequest.serializer(), RegisterRequest(deviceId, name))
        return post("/api/devices/register", body, null, RegisterResponse.serializer())
    }

    override suspend fun bindByCode(token: String, elderCode: String): String {
        val body = json.encodeToString(BindRequest.serializer(), BindRequest(elderCode))
        return post("/api/bindings", body, token, BindResponse.serializer()).elderId
    }

    override suspend fun listPeers(token: String): List<Peer> {
        return get("/api/peers", token, PeersResponse.serializer()).peers
    }

    override suspend fun deletePeer(token: String, peerId: String) = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("$baseUrl/api/bindings/$peerId")
            .delete()
            .header("Authorization", "Bearer $token")
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw ApiException(resp.code, resp.body?.string() ?: "")
        }
    }

    private suspend fun <T> post(
        path: String, body: String, bearer: String?,
        deserializer: kotlinx.serialization.DeserializationStrategy<T>,
    ): T = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url(baseUrl + path)
            .post(body.toRequestBody(JSON))
            .apply { if (bearer != null) header("Authorization", "Bearer $bearer") }
            .build()
        execute(req, deserializer)
    }

    private suspend fun <T> get(
        path: String, bearer: String?,
        deserializer: kotlinx.serialization.DeserializationStrategy<T>,
    ): T = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url(baseUrl + path)
            .get()
            .apply { if (bearer != null) header("Authorization", "Bearer $bearer") }
            .build()
        execute(req, deserializer)
    }

    private fun <T> execute(
        req: Request, deserializer: kotlinx.serialization.DeserializationStrategy<T>,
    ): T {
        client.newCall(req).execute().use { resp ->
            val text = resp.body?.string() ?: ""
            if (!resp.isSuccessful) throw ApiException(resp.code, text)
            return json.decodeFromString(deserializer, text)
        }
    }
}
