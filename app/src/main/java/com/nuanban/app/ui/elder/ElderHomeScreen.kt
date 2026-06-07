package com.nuanban.app.ui.elder

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nuanban.app.elder.isInjectorEnabled
import com.nuanban.app.elder.openAccessibilitySettings
import com.nuanban.app.ui.generateQrBitmap

@Composable
fun ElderHomeScreen(vm: ElderViewModel) {
    val state by vm.state.collectAsState()
    LaunchedEffect(Unit) { vm.ensureRegistered(android.os.Build.MODEL) }

    val context = androidx.compose.ui.platform.LocalContext.current
    // 注册完成（deviceId 就绪）后挂到全局共享信令连接，监听来电。
    // 用共享连接（非自建）——避免与来电页争抢同一 deviceId 的 presence。
    DisposableEffect(state.deviceId) {
        var remove: (() -> Unit)? = null
        val id = state.deviceId
        if (id != null) {
            val container = (context.applicationContext as com.nuanban.app.NuanbanApp).container
            val creds = kotlinx.coroutines.runBlocking { container.credentialStore.load() }
            if (creds != null) {
                container.ensureSignalingConnected(creds.deviceId, creds.token)
                remove = container.signalingHub.add { msg ->
                    if (msg is com.nuanban.app.signaling.Incoming.IncomingCall) {
                        com.nuanban.app.elder.IncomingCallActivity.start(context, msg.from)
                    }
                }
            }
        }
        onDispose { remove?.invoke() }
    }

    // 无障碍状态：从设置页返回时(ON_RESUME)重新检测
    val lifecycleOwner = LocalLifecycleOwner.current
    var a11yOn by remember { mutableStateOf(isInjectorEnabled(context)) }
    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) a11yOn = isInjectorEnabled(context)
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("让孩子扫这个码", fontSize = 28.sp)
        Text("本机：${android.os.Build.MODEL}  编号 ${state.deviceId?.takeLast(6) ?: "…"}", fontSize = 16.sp)

        if (!a11yOn) {
            Button(
                onClick = { openAccessibilitySettings(context) },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD32F2F)),
                modifier = Modifier.fillMaxWidth().height(72.dp),
            ) { Text("⚠️ 点这里开启无障碍（孩子才能帮你操作）", fontSize = 18.sp) }
        } else {
            Text("✅ 已开启无障碍，孩子可以远程帮你", fontSize = 16.sp, color = Color(0xFF2E7D32))
        }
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
