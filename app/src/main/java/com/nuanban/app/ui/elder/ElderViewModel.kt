package com.nuanban.app.ui.elder

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nuanban.app.data.Credentials
import com.nuanban.app.data.CredentialStore
import com.nuanban.app.data.ElderApi
import com.nuanban.app.pairing.PairingPayload
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class ElderUiState(
    val deviceId: String? = null,
    val qrPayload: String? = null,
    val error: String? = null,
)

class ElderViewModel(
    private val api: ElderApi,
    private val store: CredentialStore,
) : ViewModel() {
    private val _state = MutableStateFlow(ElderUiState())
    val state: StateFlow<ElderUiState> = _state.asStateFlow()

    fun ensureRegistered(name: String) {
        viewModelScope.launch {
            val existing = store.load()
            if (existing != null && existing.role == "elder") {
                _state.value = _state.value.copy(deviceId = existing.deviceId)
                return@launch
            }
            try {
                val r = api.register("elder", name)
                store.save(Credentials(r.deviceId, r.token, "elder", name))
                _state.value = _state.value.copy(deviceId = r.deviceId)
            } catch (e: Exception) {
                _state.value = _state.value.copy(error = e.message)
            }
        }
    }

    fun startPairing() {
        viewModelScope.launch {
            val c = store.load() ?: run {
                _state.value = _state.value.copy(error = "未注册"); return@launch
            }
            try {
                val code = api.startPairing(c.token)
                _state.value = _state.value.copy(qrPayload = PairingPayload.encode(c.deviceId, code))
            } catch (e: Exception) {
                _state.value = _state.value.copy(error = e.message)
            }
        }
    }
}
