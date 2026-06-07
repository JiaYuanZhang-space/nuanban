package com.nuanban.app

import android.content.Context
import com.nuanban.app.data.ApiClient
import com.nuanban.app.data.CredentialStore
import com.nuanban.app.data.DataStoreCredentialStore

class AppContainer(appContext: Context) {
    val backendHttp: String = BuildConfig.BACKEND_HTTP
    val backendWs: String = BuildConfig.BACKEND_WS
    val api: ApiClient = ApiClient(backendHttp)
    val credentialStore: CredentialStore = DataStoreCredentialStore(appContext)

    // 开发期：自建 coturn 公网地址，部署后填真实值
    val iceServers: List<org.webrtc.PeerConnection.IceServer> = listOf(
        org.webrtc.PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer()
        // 上线加： TURN: IceServer.builder("turn:<公网IP>:3478").setUsername("nuanban").setPassword("...").createIceServer()
    )
}
