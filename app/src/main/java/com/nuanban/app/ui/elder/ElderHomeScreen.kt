package com.nuanban.app.ui.elder

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nuanban.app.elder.isInjectorEnabled
import com.nuanban.app.elder.openAccessibilitySettings
import com.nuanban.app.ui.generateQrBitmap
import com.nuanban.app.ui.theme.FeishuGreen
import com.nuanban.app.ui.theme.FeishuRed
import com.nuanban.app.ui.theme.FeishuSubText

@Composable
fun ElderHomeScreen(vm: ElderViewModel, onSwitch: () -> Unit = {}) {
    val state by vm.state.collectAsState()
    LaunchedEffect(Unit) { vm.load() }

    val context = androidx.compose.ui.platform.LocalContext.current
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
        Modifier.fillMaxSize().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            Text("暖伴", fontSize = 26.sp, fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary)
            TextButton(onClick = onSwitch) { Text("切换身份", fontSize = 14.sp) }
        }
        Text("本机 ${android.os.Build.MODEL}", fontSize = 13.sp, color = FeishuSubText)

        // 无障碍状态卡
        if (!a11yOn) {
            Card(
                onClick = { openAccessibilitySettings(context) },
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = FeishuRed),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(20.dp)) {
                    Text("⚠️ 还差一步", color = MaterialTheme.colorScheme.onError,
                        fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Text("点这里开启「无障碍」，孩子才能帮你操作",
                        color = MaterialTheme.colorScheme.onError, fontSize = 15.sp)
                }
            }
        } else {
            Text("✅ 已开启无障碍，孩子可以远程帮你", color = FeishuGreen, fontSize = 14.sp)
        }

        // 永久编号 + 二维码卡
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                Modifier.fillMaxWidth().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text("让孩子扫码，或输入下面的编号", fontSize = 20.sp, fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center)
                val qr = state.qrPayload
                val id = state.deviceId
                if (qr != null) {
                    Image(generateQrBitmap(qr).asImageBitmap(), contentDescription = "绑定二维码",
                        modifier = Modifier.size(260.dp))
                }
                if (id != null) {
                    Text("我的编号", fontSize = 14.sp, color = FeishuSubText)
                    Text(id, fontSize = 22.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                }
            }
        }

        state.error?.let { Text("出错：$it", fontSize = 14.sp, color = FeishuRed) }
    }
}
