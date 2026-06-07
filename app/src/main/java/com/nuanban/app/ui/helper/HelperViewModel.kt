package com.nuanban.app.ui.helper

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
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
    val lastBoundElderId: String? = null,
    val error: String? = null,
)

class HelperViewModel(
    private val api: HelperApi,
    private val store: CredentialStore,
) : ViewModel() {
    private val _state = MutableStateFlow(HelperUiState())
    val state: StateFlow<HelperUiState> = _state.asStateFlow()

    fun ensureRegistered(name: String) {
        viewModelScope.launch {
            val existing = store.load()
            if (existing != null && existing.role == "helper") {
                _state.value = _state.value.copy(deviceId = existing.deviceId)
                refreshPeers(); return@launch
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
                refreshPeers()
            } catch (e: Exception) {
                _state.value = _state.value.copy(error = e.message)
            }
        }
    }

    fun refreshPeers() {
        viewModelScope.launch {
            val c = store.load() ?: return@launch
            try {
                _state.value = _state.value.copy(peers = api.listPeers(c.token))
            } catch (e: Exception) {
                _state.value = _state.value.copy(error = e.message)
            }
        }
    }
}
