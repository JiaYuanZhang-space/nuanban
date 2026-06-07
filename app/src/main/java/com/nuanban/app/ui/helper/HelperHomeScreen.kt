package com.nuanban.app.ui.helper

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions

@Composable
fun HelperHomeScreen(vm: HelperViewModel) {
    val state by vm.state.collectAsState()
    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(Unit) { vm.ensureRegistered(android.os.Build.MODEL) }

    val scanLauncher = rememberLauncherForActivityResult(ScanContract()) { result ->
        result.contents?.let { vm.onScanned(it) }
    }

    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("我家的人", fontSize = 28.sp)
        Text("本机：${android.os.Build.MODEL}  编号 ${state.deviceId?.takeLast(6) ?: "…"}", fontSize = 16.sp)
        Button(
            onClick = {
                scanLauncher.launch(ScanOptions().setOrientationLocked(false).setPrompt("对准老人手机上的码"))
            },
            modifier = Modifier.fillMaxWidth().height(80.dp)
        ) { Text("扫码绑定老人", fontSize = 22.sp) }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(state.peers) { p ->
                Button(onClick = { com.nuanban.app.helper.CallActivity.start(context, p.deviceId) }, modifier = Modifier.fillMaxWidth().height(72.dp)) {
                    Text("帮 ${p.name}  ·  编号 ${p.deviceId.takeLast(6)}", fontSize = 20.sp)
                }
            }
        }
        state.error?.let { Text("出错：$it", fontSize = 18.sp) }
    }
}
