package com.nuanban.app.ui.helper

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nuanban.app.data.AliasStore
import com.nuanban.app.data.Credentials
import com.nuanban.app.data.CredentialStore
import com.nuanban.app.data.HelperApi
import com.nuanban.app.data.Peer
import com.nuanban.app.pairing.PairingPayload
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class HelperUiState(
    val deviceId: String? = null,
    val peers: List<Peer> = emptyList(),
    val aliases: Map<String, String> = emptyMap(),  // peerId -> 本地别名
    val lastBoundElderId: String? = null,
    val error: String? = null,
) {
    // 列表显示名：有别名用别名，否则用对端注册名
    fun displayName(p: Peer): String = aliases[p.deviceId] ?: p.name
}

class HelperViewModel(
    private val api: HelperApi,
    private val store: CredentialStore,
    private val aliasStore: AliasStore,
) : ViewModel() {
    private val _state = MutableStateFlow(HelperUiState())
    val state: StateFlow<HelperUiState> = _state.asStateFlow()

    fun ensureRegistered(name: String) {
        viewModelScope.launch {
            val existing = store.load()
            if (existing != null && existing.role == "helper") {
                _state.value = _state.value.copy(deviceId = existing.deviceId)
                reload(existing); return@launch
            }
            try {
                val r = api.register("helper", name)
                store.save(Credentials(r.deviceId, r.token, "helper", name))
                _state.value = _state.value.copy(deviceId = r.deviceId)
            } catch (e: Exception) {
                _state.value = _state.value.copy(error = e.message)
            }
        }
    }

    fun onScanned(raw: String) {
        val payload = PairingPayload.decode(raw) ?: run {
            _state.value = _state.value.copy(error = "二维码无效"); return
        }
        viewModelScope.launch {
            val c = store.load() ?: run { _state.value = _state.value.copy(error = "未注册"); return@launch }
            try {
                val elderId = api.createBinding(c.token, payload.code)
                _state.value = _state.value.copy(lastBoundElderId = elderId)
                reload(c)
            } catch (e: Exception) {
                _state.value = _state.value.copy(error = e.message)
            }
        }
    }

    fun refreshPeers() {
        viewModelScope.launch {
            val c = store.load() ?: return@launch
            reload(c)
        }
    }

    fun deletePeer(peerId: String) {
        viewModelScope.launch {
            val c = store.load() ?: return@launch
            try {
                api.deletePeer(c.token, peerId)
                aliasStore.remove(peerId)
                reload(c)
            } catch (e: Exception) {
                _state.value = _state.value.copy(error = e.message)
            }
        }
    }

    fun setAlias(peerId: String, alias: String) {
        viewModelScope.launch {
            if (alias.isBlank()) aliasStore.remove(peerId) else aliasStore.set(peerId, alias.trim())
            _state.value = _state.value.copy(aliases = aliasStore.all())
        }
    }

    // 拉取对端列表 + 别名
    private suspend fun reload(c: Credentials) {
        try {
            _state.value = _state.value.copy(
                peers = api.listPeers(c.token),
                aliases = aliasStore.all(),
            )
        } catch (e: Exception) {
            _state.value = _state.value.copy(error = e.message)
        }
    }
}
