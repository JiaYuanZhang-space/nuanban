package com.nuanban.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModel
import com.nuanban.app.AppContainer
import com.nuanban.app.data.AliasStore
import com.nuanban.app.data.CredentialStore
import com.nuanban.app.data.DeviceIdentity
import com.nuanban.app.data.HelperApi
import com.nuanban.app.ui.elder.ElderHomeScreen
import com.nuanban.app.ui.elder.ElderViewModel
import com.nuanban.app.ui.helper.HelperHomeScreen
import com.nuanban.app.ui.helper.HelperViewModel
import com.nuanban.app.ui.role.RoleScreen

@Suppress("UNCHECKED_CAST")
private class VMFactory(
    private val api: HelperApi,
    private val store: CredentialStore,
    private val aliasStore: AliasStore,
) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T = when {
        modelClass.isAssignableFrom(ElderViewModel::class.java) -> ElderViewModel(store) as T
        modelClass.isAssignableFrom(HelperViewModel::class.java) -> HelperViewModel(api, store, aliasStore) as T
        else -> throw IllegalArgumentException("unknown vm $modelClass")
    }
}

@Composable
fun AppNav(container: AppContainer) {
    val factory = remember { VMFactory(container.api, container.credentialStore, container.aliasStore) }
    val context = androidx.compose.ui.platform.LocalContext.current
    var mode by remember { mutableStateOf<String?>(null) }
    var booted by remember { mutableStateOf(false) }
    var bootError by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableStateOf(0) }

    // 启动：按设备指纹确保已注册（幂等），再读上次模式。
    // 首次安装若离线，register 会抛错——捕获后显示错误+重试，而不是卡在空白屏。
    LaunchedEffect(retry) {
        booted = false
        bootError = null
        try {
            val fp = DeviceIdentity.fingerprint(context.applicationContext)
            container.ensureRegistered(fp, android.os.Build.MODEL)
            mode = container.credentialStore.loadMode()
        } catch (e: Exception) {
            bootError = e.message ?: "网络连接失败"
        }
        booted = true
    }
    if (!booted) return
    bootError?.let { err ->
        BootErrorScreen(message = err, onRetry = { retry++ })
        return
    }

    val scope = rememberCoroutineScope()
    // 切换身份：只清"当前模式"回到角色选择；身份/绑定/信令连接全不动。
    val onSwitch: () -> Unit = {
        scope.launch { container.credentialStore.saveMode(null); mode = null }
    }
    val onChoose: (String) -> Unit = { chosen ->
        scope.launch { container.credentialStore.saveMode(chosen); mode = chosen }
    }

    when (mode) {
        "elder" -> ElderHomeScreen(viewModel(factory = factory), onSwitch)
        "helper" -> HelperHomeScreen(viewModel(factory = factory), onSwitch)
        else -> RoleScreen(onChoose = onChoose)
    }
}

@Composable
private fun BootErrorScreen(message: String, onRetry: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("连不上服务器", fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text(message, fontSize = 14.sp)
        Spacer(Modifier.height(20.dp))
        Button(onClick = onRetry) { Text("重试", fontSize = 16.sp) }
    }
}
