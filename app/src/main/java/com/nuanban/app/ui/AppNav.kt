package com.nuanban.app.ui

import androidx.compose.runtime.*
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModel
import com.nuanban.app.AppContainer
import com.nuanban.app.data.AliasStore
import com.nuanban.app.data.ApiClient
import com.nuanban.app.data.CredentialStore
import com.nuanban.app.ui.elder.ElderHomeScreen
import com.nuanban.app.ui.elder.ElderViewModel
import com.nuanban.app.ui.helper.HelperHomeScreen
import com.nuanban.app.ui.helper.HelperViewModel
import com.nuanban.app.ui.role.RoleScreen

@Suppress("UNCHECKED_CAST")
private class VMFactory(
    private val api: ApiClient,
    private val store: CredentialStore,
    private val aliasStore: AliasStore,
) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T = when {
        modelClass.isAssignableFrom(ElderViewModel::class.java) -> ElderViewModel(api, store) as T
        modelClass.isAssignableFrom(HelperViewModel::class.java) -> HelperViewModel(api, store, aliasStore) as T
        else -> throw IllegalArgumentException("unknown vm $modelClass")
    }
}

@Composable
fun AppNav(container: AppContainer) {
    val factory = remember { VMFactory(container.api, container.credentialStore, container.aliasStore) }
    var role by remember { mutableStateOf<String?>(null) }
    var booted by remember { mutableStateOf(false) }

    // 启动时读已存角色——配对过就直接进对应主屏，不用每次重选。
    LaunchedEffect(Unit) {
        role = container.credentialStore.load()?.role
        booted = true
    }
    if (!booted) return

    when (role) {
        "elder" -> ElderHomeScreen(viewModel(factory = factory))
        "helper" -> HelperHomeScreen(viewModel(factory = factory))
        else -> RoleScreen(onChoose = { role = it })
    }
}
