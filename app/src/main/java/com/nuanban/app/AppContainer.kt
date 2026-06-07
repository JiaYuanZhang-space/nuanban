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
}
