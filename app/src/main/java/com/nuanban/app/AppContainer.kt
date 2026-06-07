package com.nuanban.app

import android.content.Context

// 手动依赖容器。后续任务在此装配 ApiClient / SignalingClient / CredentialStore。
class AppContainer(private val appContext: Context) {
    val backendHttp: String = BuildConfig.BACKEND_HTTP
    val backendWs: String = BuildConfig.BACKEND_WS
}
