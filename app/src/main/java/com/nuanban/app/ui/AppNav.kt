package com.nuanban.app.ui

import androidx.compose.runtime.*
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModel
import com.nuanban.app.AppContainer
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
) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T = when {
        modelClass.isAssignableFrom(ElderViewModel::class.java) -> ElderViewModel(api, store) as T
        modelClass.isAssignableFrom(HelperViewModel::class.java) -> HelperViewModel(api, store) as T
        else -> throw IllegalArgumentException("unknown vm $modelClass")
    }
}

@Composable
fun AppNav(container: AppContainer) {
    var role by remember { mutableStateOf<String?>(null) }
    val factory = remember { VMFactory(container.api, container.credentialStore) }

    when (role) {
        "elder" -> ElderHomeScreen(viewModel(factory = factory))
        "helper" -> HelperHomeScreen(viewModel(factory = factory))
        else -> RoleScreen(onChoose = { role = it })
    }
}
