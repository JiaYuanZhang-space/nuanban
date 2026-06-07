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
    LaunchedEffect(Unit) { vm.ensureRegistered("家里老人") }

    val context = androidx.compose.ui.platform.LocalContext.current
    DisposableEffect(Unit) {
        val container = (context.applicationContext as com.nuanban.app.NuanbanApp).container
        val creds = kotlinx.coroutines.runBlocking { container.credentialStore.load() }
        var sc: com.nuanban.app.signaling.SignalingClient? = null
        if (creds != null) {
            sc = com.nuanban.app.signaling.SignalingClient(container.backendWs, onIncoming = { msg ->
                if (msg is com.nuanban.app.signaling.Incoming.IncomingCall) {
                    com.nuanban.app.elder.IncomingCallActivity.start(context, msg.from)
                }
            })
            sc.connect(creds.deviceId, creds.token)
        }
        onDispose { sc?.close() }
    }

    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("让孩子扫这个码", fontSize = 28.sp)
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
