package com.nuanban.app

import android.content.Context
import com.nuanban.app.data.ApiClient
import com.nuanban.app.data.CredentialStore
import com.nuanban.app.data.DataStoreCredentialStore
import com.nuanban.app.signaling.SignalingClient
import com.nuanban.app.signaling.SignalingHub

class AppContainer(appContext: Context) {
    val backendHttp: String = BuildConfig.BACKEND_HTTP
    val backendWs: String = BuildConfig.BACKEND_WS
    val api: ApiClient = ApiClient(backendHttp)
    val credentialStore: CredentialStore = DataStoreCredentialStore(appContext)
    val aliasStore: com.nuanban.app.data.AliasStore = com.nuanban.app.data.DataStoreAliasStore(appContext)

    // 全进程共享的单个信令连接 + 分发器。老人端主屏监听与来电页都复用它，
    // 避免同一 deviceId 多连接互相顶掉 presence（通话后掉线的根因）。
    val signalingHub = SignalingHub()
    var signaling: SignalingClient = SignalingClient(backendWs) { signalingHub.emit(it) }
        private set
    @Volatile private var signalingStarted = false
    @Synchronized fun ensureSignalingConnected(deviceId: String, token: String) {
        if (signalingStarted) return
        signalingStarted = true
        signaling.connect(deviceId, token)
    }

    // 启动引导：确保本机已注册（按设备指纹幂等 upsert）。返回凭证。
    suspend fun ensureRegistered(deviceId: String, name: String): com.nuanban.app.data.Credentials {
        credentialStore.load()?.let { return it }
        val r = api.register(deviceId, name)
        val c = com.nuanban.app.data.Credentials(r.deviceId, r.token, name)
        credentialStore.save(c)
        return c
    }

    // STUN（公网）+ 可选 TURN（部署 coturn 后经 BuildConfig 注入）。
    val iceServers: List<org.webrtc.PeerConnection.IceServer> = buildList {
        add(org.webrtc.PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer())
        if (BuildConfig.TURN_URL.isNotBlank()) {
            add(
                org.webrtc.PeerConnection.IceServer.builder(BuildConfig.TURN_URL)
                    .setUsername(BuildConfig.TURN_USER)
                    .setPassword(BuildConfig.TURN_PASS)
                    .createIceServer()
            )
        }
    }
}
