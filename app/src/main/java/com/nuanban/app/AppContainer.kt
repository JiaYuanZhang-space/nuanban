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
    val signaling: SignalingClient = SignalingClient(backendWs) { signalingHub.emit(it) }
    @Volatile private var signalingStarted = false
    @Synchronized fun ensureSignalingConnected(deviceId: String, token: String) {
        if (signalingStarted) return
        signalingStarted = true
        signaling.connect(deviceId, token)
    }

    // 开发期：自建 coturn 公网地址，部署后填真实值
    val iceServers: List<org.webrtc.PeerConnection.IceServer> = listOf(
        org.webrtc.PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer()
        // 上线加： TURN: IceServer.builder("turn:<公网IP>:3478").setUsername("nuanban").setPassword("...").createIceServer()
    )
}
