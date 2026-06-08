package com.nuanban.app.ui

import androidx.compose.runtime.*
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

    // 启动：按设备指纹确保已注册（幂等），再读上次模式。
    LaunchedEffect(Unit) {
        val fp = DeviceIdentity.fingerprint(context.applicationContext)
        container.ensureRegistered(fp, android.os.Build.MODEL)
        mode = container.credentialStore.loadMode()
        booted = true
    }
    if (!booted) return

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
