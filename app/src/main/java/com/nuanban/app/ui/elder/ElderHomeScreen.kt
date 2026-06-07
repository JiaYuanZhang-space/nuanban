package com.nuanban.app.ui.elder

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuanban.app.ui.generateQrBitmap

@Composable
fun ElderHomeScreen(vm: ElderViewModel) {
    val state by vm.state.collectAsState()
    LaunchedEffect(Unit) { vm.ensureRegistered(android.os.Build.MODEL) }

    val context = androidx.compose.ui.platform.LocalContext.current
    // 注册完成（deviceId 就绪）后再连信令监听来电——避免首次进屏 creds 尚未保存的竞态。
    DisposableEffect(state.deviceId) {
        var sc: com.nuanban.app.signaling.SignalingClient? = null
        val id = state.deviceId
        if (id != null) {
            val container = (context.applicationContext as com.nuanban.app.NuanbanApp).container
            val creds = kotlinx.coroutines.runBlocking { container.credentialStore.load() }
            if (creds != null) {
                sc = com.nuanban.app.signaling.SignalingClient(container.backendWs, onIncoming = { msg ->
                    if (msg is com.nuanban.app.signaling.Incoming.IncomingCall) {
                        com.nuanban.app.elder.IncomingCallActivity.start(context, msg.from)
                    }
                })
                sc.connect(creds.deviceId, creds.token)
            }
        }
        onDispose { sc?.close() }
    }

    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("让孩子扫这个码", fontSize = 28.sp)
        Text("本机：${android.os.Build.MODEL}  编号 ${state.deviceId?.takeLast(6) ?: "…"}", fontSize = 16.sp)
        val qr = state.qrPayload
        if (qr != null) {
            Image(generateQrBitmap(qr).asImageBitmap(), contentDescription = "配对二维码",
                modifier = Modifier.size(280.dp))
        } else {
            Button(onClick = { vm.startPairing() }, modifier = Modifier.height(88.dp)) {
                Text("生成配对码", fontSize = 24.sp)
            }
        }
        state.error?.let { Text("出错：$it", fontSize = 18.sp) }
    }
}
