package com.nuanban.app.ui.elder

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nuanban.app.data.CredentialStore
import com.nuanban.app.pairing.ElderCode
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
    private val store: CredentialStore,
) : ViewModel() {
    private val _state = MutableStateFlow(ElderUiState())
    val state: StateFlow<ElderUiState> = _state.asStateFlow()

    // 读取本机永久编号；QR 内容即编号（注册已在 bootstrap 完成）。
    fun load() {
        viewModelScope.launch {
            val c = store.load() ?: run {
                _state.value = _state.value.copy(error = "未注册"); return@launch
            }
            _state.value = _state.value.copy(
                deviceId = c.deviceId,
                qrPayload = ElderCode.encode(c.deviceId),
            )
        }
    }
}
