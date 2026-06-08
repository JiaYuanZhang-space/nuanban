package com.nuanban.app.ui.helper

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nuanban.app.data.AliasStore
import com.nuanban.app.data.Credentials
import com.nuanban.app.data.CredentialStore
import com.nuanban.app.data.HelperApi
import com.nuanban.app.data.Peer
import com.nuanban.app.pairing.ElderCode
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

    // 读本机编号 + 拉对端列表（注册已在 bootstrap 完成）。
    fun load() {
        viewModelScope.launch {
            val c = store.load() ?: return@launch
            _state.value = _state.value.copy(deviceId = c.deviceId)
            reload(c)
        }
    }

    // raw 可为扫码结果（带 nuanban: 前缀）或手动输入的纯编号。
    fun bind(raw: String) {
        val code = ElderCode.decode(raw) ?: run {
            _state.value = _state.value.copy(error = "编号无效"); return
        }
        viewModelScope.launch {
            val c = store.load() ?: run {
                _state.value = _state.value.copy(error = "未注册"); return@launch
            }
            try {
                val elderId = api.bindByCode(c.token, code)
                _state.value = _state.value.copy(lastBoundElderId = elderId, error = null)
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
